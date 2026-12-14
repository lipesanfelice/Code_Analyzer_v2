package br.ufsm.codeanalyzer.web;

import br.ufsm.codeanalyzer.analise.Analise;
import br.ufsm.codeanalyzer.analise.AnaliseDto;
import br.ufsm.codeanalyzer.analise.ExecucaoTestes;
import br.ufsm.codeanalyzer.analise.ExportadorRelatorio;
import br.ufsm.codeanalyzer.analise.GerenciadorAnalises;
import br.ufsm.codeanalyzer.entrada.EntradaInvalidaException;
import br.ufsm.codeanalyzer.entrada.EntradaProjeto;
import br.ufsm.codeanalyzer.entrada.LeitorEntrada;
import br.ufsm.codeanalyzer.linguagem.Linguagem;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * API das análises.
 *
 * <ul>
 *   <li>{@code POST /api/analises} — envia código colado, um arquivo ou um projeto .zip</li>
 *   <li>{@code GET /api/analises/{id}} — estado e resultados</li>
 *   <li>{@code GET /api/analises/{id}/eventos} — progresso em tempo real (Server-Sent Events)</li>
 *   <li>{@code POST /api/analises/{id}/cancelar} — cancela a análise</li>
 *   <li>{@code GET /api/analises/{id}/download} — testes gerados + relatório (.zip)</li>
 *   <li>{@code POST /api/analises/{id}/execucoes} — executa novamente todos os testes ou só os escolhidos</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/analises")
public class AnaliseController {

    private final GerenciadorAnalises gerenciador;
    private final LeitorEntrada leitor;
    private final ExecucaoTestes execucaoTestes;

    public AnaliseController(GerenciadorAnalises gerenciador, LeitorEntrada leitor, ExecucaoTestes execucaoTestes) {
        this.gerenciador = gerenciador;
        this.leitor = leitor;
        this.execucaoTestes = execucaoTestes;
    }

    /** Requisição JSON para código colado (útil para integrar com scripts e pipelines de CI). */
    public record CodigoRequest(String codigo, String linguagem, String nome) {
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AnaliseDto> criarMultipart(
            @RequestParam(value = "arquivo", required = false) MultipartFile arquivo,
            @RequestParam(value = "codigo", required = false) String codigo,
            @RequestParam(value = "linguagem", required = false) String linguagem,
            @RequestParam(value = "nome", required = false) String nome) throws IOException {
        if (arquivo != null && !arquivo.isEmpty()) {
            EntradaProjeto projeto = leitor.deArquivo(arquivo.getOriginalFilename(), arquivo.getBytes());
            String original = arquivo.getOriginalFilename() == null ? "arquivo" : arquivo.getOriginalFilename();
            String origem = original.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")
                    ? "Projeto " + original + " (" + projeto.alvos().size() + " arquivo(s) analisado(s))"
                    : "Arquivo " + original;
            return aceitar(gerenciador.iniciar(projeto, origem));
        }
        if (arquivo != null && codigo == null) {
            throw new EntradaInvalidaException("O arquivo enviado está vazio.");
        }
        return criarDeCodigo(new CodigoRequest(codigo, linguagem, nome));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AnaliseDto> criarDeCodigo(@RequestBody CodigoRequest req) {
        Linguagem lang = Linguagem.porId(req.linguagem()).orElse(null);
        if (lang == null && req.linguagem() != null && !req.linguagem().isBlank()) {
            throw new EntradaInvalidaException("Linguagem não suportada: " + req.linguagem());
        }
        if (lang == null && req.nome() != null) {
            lang = Linguagem.porNomeArquivo(req.nome()).orElse(null);
        }
        EntradaProjeto projeto = leitor.deCodigoColado(req.codigo(), lang, req.nome());
        return aceitar(gerenciador.iniciar(projeto, "Código colado (" + projeto.alvos().get(0).caminho() + ")"));
    }

    private ResponseEntity<AnaliseDto> aceitar(Analise analise) {
        return ResponseEntity.accepted()
                .location(URI.create("/api/analises/" + analise.id()))
                .body(analise.paraDto());
    }

    @GetMapping("/{id}")
    public AnaliseDto obter(@PathVariable String id) {
        return buscar(id).paraDto();
    }

    @GetMapping(value = "/{id}/eventos", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter eventos(@PathVariable String id,
                              @RequestHeader(value = "Last-Event-ID", required = false) String ultimoEvento) {
        Analise analise = buscar(id);
        long ultimo;
        try {
            ultimo = ultimoEvento == null ? 0 : Long.parseLong(ultimoEvento.trim());
        } catch (NumberFormatException e) {
            ultimo = 0;
        }
        return ConexaoSse.abrir(analise, ultimo);
    }

    @PostMapping("/{id}/cancelar")
    public ResponseEntity<AnaliseDto> cancelar(@PathVariable String id) {
        Analise analise = buscar(id);
        if (!gerenciador.cancelar(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A análise já foi encerrada.");
        }
        return ResponseEntity.accepted().body(analise.paraDto());
    }

    /**
     * Pedido de execução: {@code {"arquivos": [{"indice": 0, "testes": ["id", ...]}]}}. Sem
     * {@code arquivos} (ou corpo vazio) executa tudo; {@code testes} vazio executa o arquivo inteiro.
     */
    public record ExecucaoRequest(java.util.List<ExecucaoTestes.Pedido> arquivos) {
    }

    @PostMapping("/{id}/execucoes")
    public AnaliseDto executarTestes(@PathVariable String id, @RequestBody(required = false) ExecucaoRequest req) {
        Analise analise = buscar(id);
        try {
            execucaoTestes.executar(analise, req == null ? null : req.arquivos());
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }
        return analise.paraDto();
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> download(@PathVariable String id) {
        AnaliseDto dto = buscar(id).paraDto();
        String nome = "code-analyzer-" + dto.id().substring(0, 8) + ".zip";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(nome, StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(ExportadorRelatorio.zip(dto));
    }

    private Analise buscar(String id) {
        return gerenciador.buscar(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Análise não encontrada. Os resultados ficam disponíveis por tempo limitado após a conclusão."));
    }
}
