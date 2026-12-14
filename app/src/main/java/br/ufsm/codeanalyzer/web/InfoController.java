package br.ufsm.codeanalyzer.web;

import br.ufsm.codeanalyzer.analise.GerenciadorAnalises;
import br.ufsm.codeanalyzer.analise.PipelineAnalise;
import br.ufsm.codeanalyzer.config.AppProperties;
import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.execucao.ExecutorTestes;
import br.ufsm.codeanalyzer.ia.ClienteIa;
import br.ufsm.codeanalyzer.linguagem.Linguagem;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

/** Informações para a interface: IA configurada, linguagens suportadas e limites. */
@RestController
@RequestMapping("/api/info")
public class InfoController {

    private final ClienteIa ia;
    private final PipelineAnalise pipeline;
    private final GerenciadorAnalises gerenciador;
    private final AppProperties props;
    private final String versao;
    private final DataSize maxUpload;

    public InfoController(ClienteIa ia, PipelineAnalise pipeline, GerenciadorAnalises gerenciador, AppProperties props,
                          ObjectProvider<BuildProperties> build,
                          @Value("${spring.servlet.multipart.max-file-size:10MB}") DataSize maxUpload) {
        this.ia = ia;
        this.pipeline = pipeline;
        this.gerenciador = gerenciador;
        this.props = props;
        BuildProperties b = build.getIfAvailable();
        this.versao = b == null ? "dev" : b.getVersion();
        this.maxUpload = maxUpload;
    }

    public record Info(String versao, IaInfo ia, boolean execucaoHabilitada, int maxTentativas,
                       Limites limites, int analisesEmAndamento, List<LinguagemInfo> linguagens) {
    }

    /** {@code problema}: motivo de a IA não poder ser usada agora (ex.: Ollama fechado), ou null. */
    public record IaInfo(boolean configurada, String descricao, String problema) {
    }

    public record Limites(int maxArquivos, long maxBytesPorArquivo, long maxBytesUpload) {
    }

    public record LinguagemInfo(String id, String nome, List<String> extensoes, String frameworkTeste,
                                String executor, boolean executavel) {
    }

    @GetMapping
    public Info info() {
        List<LinguagemInfo> linguagens = Arrays.stream(Linguagem.values()).map(l -> {
            ArquivoFonte exemplo = new ArquivoFonte("exemplo." + l.extensaoPadrao(), l, "");
            ExecutorTestes executor = pipeline.executorPara(exemplo).orElse(null);
            boolean executavel = executor != null && executor.disponivel() && props.execucao().habilitada();
            return new LinguagemInfo(l.id(), l.nome(), l.extensoes(), l.frameworkTeste(),
                    executor == null ? null : executor.ferramenta(), executavel);
        }).toList();
        return new Info(versao, new IaInfo(ia.configurado(), ia.descricao(),
                        ia.configurado() ? ia.problema().orElse(null) : null), props.execucao().habilitada(),
                props.execucao().maxTentativas(),
                new Limites(props.entrada().maxArquivos(), props.entrada().maxBytesPorArquivo(), maxUpload.toBytes()),
                gerenciador.emAndamento(), linguagens);
    }
}
