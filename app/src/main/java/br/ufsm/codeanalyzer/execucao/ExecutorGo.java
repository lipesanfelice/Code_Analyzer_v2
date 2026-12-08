package br.ufsm.codeanalyzer.execucao;

import br.ufsm.codeanalyzer.config.AppProperties;
import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.entrada.EntradaProjeto;
import br.ufsm.codeanalyzer.linguagem.ConvencoesTeste;
import br.ufsm.codeanalyzer.linguagem.Linguagem;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Executa testes gerados para Go com {@code go test}, medindo a cobertura de instruções.
 * Somente a biblioteca padrão é suportada: downloads de módulos ficam desabilitados.
 */
@Component
public class ExecutorGo implements ExecutorTestes {

    static final String MODULO = "usuario";
    private static final Pattern RESULTADO_TESTE = Pattern.compile("(?m)^--- (PASS|FAIL|SKIP): ");
    private static final Pattern BLOCO = Pattern.compile("^(.+):(\\d+)\\.\\d+,(\\d+)\\.\\d+ \\d+ (\\d+)$");
    private static final Pattern FUNCAO = Pattern.compile("^func\\s+(?:\\(\\s*\\w*\\s*\\*?\\s*(\\w+)[^)]*\\)\\s*)?(\\w+)");

    private final AppProperties.Execucao config;
    private final Deteccao<Boolean> instalado;
    private final Path cache;

    public ExecutorGo(AppProperties props) {
        this.config = props.execucao();
        this.cache = Path.of(System.getProperty("java.io.tmpdir"), "code-analyzer-gocache");
        this.instalado = new Deteccao<>(() -> ProcessoExterno.comandoDisponivel(List.of("go", "version"),
                Path.of(System.getProperty("java.io.tmpdir"))));
    }

    @Override
    public Linguagem linguagem() {
        return Linguagem.GO;
    }

    @Override
    public boolean disponivel() {
        return instalado.obter();
    }

    @Override
    public String ferramenta() {
        return "go test + cobertura";
    }

    @Override
    public ResultadoExecucao executar(Path diretorio, EntradaProjeto projeto, ArquivoFonte alvo, String codigoTeste) {
        if (!disponivel()) {
            return ResultadoExecucao.naoExecutado("Go não está instalado neste servidor.");
        }
        try {
            Arquivos.escreverFontes(diretorio, projeto.fontes().stream().filter(f -> f.linguagem() == Linguagem.GO).toList());
            Arquivos.escrever(diretorio, alvo.caminho(), alvo.conteudo());
            Files.writeString(diretorio.resolve("go.mod"), "module " + MODULO + "\n\ngo 1.21\n", StandardCharsets.UTF_8);
            String pacote = "./" + (alvo.diretorio().isEmpty() ? "" : alvo.diretorio() + "/");
            Map<String, String> ambiente = Map.of(
                    "GOCACHE", cache.toAbsolutePath().toString(),
                    "GOPATH", diretorio.resolve(".gopath").toAbsolutePath().toString(),
                    "GOPROXY", "off",
                    "GOFLAGS", "-mod=mod",
                    "GOTOOLCHAIN", "local",
                    "GOTELEMETRY", "off",
                    "GOWORK", "off",
                    "CGO_ENABLED", "0");

            // O código do usuário compila sozinho (antes de existir o arquivo de teste)?
            ProcessoExterno.Saida build = ProcessoExterno.executar(
                    List.of("go", "build", "-o", diretorio.resolve(".saida-build").toString(), pacote),
                    diretorio, ambiente, config.timeout(), config.maxSaidaCaracteres());
            if (build.tempoEsgotado() || !build.ok()) {
                return new ResultadoExecucao(Situacao.FONTE_NAO_COMPILA,
                        "O código enviado não compila (apenas a biblioteca padrão é suportada):\n" + build.texto(),
                        null, null, null);
            }

            String relativoTeste = Arquivos.irmao(alvo, ConvencoesTeste.nomeArquivoTeste(alvo, codigoTeste));
            Arquivos.escrever(diretorio, relativoTeste, codigoTeste);
            Path perfil = diretorio.resolve("cobertura.out");
            ProcessoExterno.Saida saida = ProcessoExterno.executar(
                    List.of("go", "test", "-count=1", "-v", "-coverprofile=" + perfil, pacote),
                    diretorio, ambiente, config.timeout(), config.maxSaidaCaracteres());
            if (saida.tempoEsgotado()) {
                return new ResultadoExecucao(Situacao.TEMPO_ESGOTADO, "Os testes excederam o tempo limite de "
                        + config.timeout().toSeconds() + "s.\n" + saida.texto(), null, null, null);
            }
            String texto = saida.texto();
            if (texto.contains("[build failed]") || texto.contains("[setup failed]")) {
                return new ResultadoExecucao(Situacao.ERRO_COMPILACAO, texto, null, null, null);
            }
            int executados = 0;
            int falhas = 0;
            Matcher m = RESULTADO_TESTE.matcher(texto);
            while (m.find()) {
                if (!m.group(1).equals("SKIP")) {
                    executados++;
                }
                if (m.group(1).equals("FAIL")) {
                    falhas++;
                }
            }
            Cobertura cobertura = Files.isRegularFile(perfil)
                    ? converterPerfil(Files.readString(perfil, StandardCharsets.UTF_8), MODULO + "/" + alvo.caminho(), alvo.conteudo())
                    : null;
            Situacao situacao;
            if (executados == 0) {
                situacao = Situacao.REPROVADO;
                texto = "Nenhum teste foi encontrado (funções devem se chamar TestXxx(t *testing.T)).\n" + texto;
            } else {
                situacao = saida.ok() && falhas == 0 ? Situacao.APROVADO : Situacao.REPROVADO;
            }
            return new ResultadoExecucao(situacao, texto, executados, falhas, cobertura);
        } catch (IOException e) {
            return ResultadoExecucao.naoExecutado("Falha ao preparar a execução: " + e.getMessage());
        }
    }

    /** Converte o perfil de cobertura do Go (blocos de linhas) em {@link Cobertura} do arquivo informado. */
    static Cobertura converterPerfil(String perfil, String arquivo, String codigoFonte) {
        Set<Integer> cobertas = new HashSet<>();
        Set<Integer> naoCobertas = new HashSet<>();
        boolean encontrado = false;
        for (String linha : perfil.split("\n")) {
            Matcher m = BLOCO.matcher(linha.strip());
            if (!m.matches() || !m.group(1).equals(arquivo)) {
                continue;
            }
            encontrado = true;
            int inicio = Integer.parseInt(m.group(2));
            int fim = Integer.parseInt(m.group(3));
            boolean executado = Long.parseLong(m.group(4)) > 0;
            for (int l = inicio; l <= fim; l++) {
                (executado ? cobertas : naoCobertas).add(l);
            }
        }
        if (!encontrado) {
            return null;
        }
        // Um bloco executado e outro não podem compartilhar a linha da chave "}"; isso não é cobertura parcial
        Set<Integer> compartilhadas = new HashSet<>(cobertas);
        compartilhadas.retainAll(naoCobertas);
        String[] linhasFonte = codigoFonte.split("\n", -1);
        for (int l : compartilhadas) {
            String texto = l - 1 < linhasFonte.length ? linhasFonte[l - 1].strip() : "";
            if (texto.startsWith("}")) {
                cobertas.remove(l);
            }
        }
        return Cobertura.dasLinhas(cobertas, naoCobertas, 0, 0, funcoes(codigoFonte, cobertas, naoCobertas));
    }

    /** Cobertura por função: linhas entre a declaração de uma função e a próxima. */
    private static List<Cobertura.MetodoCobertura> funcoes(String codigo, Set<Integer> cobertas, Set<Integer> naoCobertas) {
        String[] linhas = codigo.split("\n", -1);
        List<Integer> inicios = new ArrayList<>();
        Map<Integer, String[]> nomes = new HashMap<>();
        for (int i = 0; i < linhas.length; i++) {
            Matcher m = FUNCAO.matcher(linhas[i]);
            if (m.find()) {
                inicios.add(i + 1);
                nomes.put(i + 1, new String[]{m.group(1) == null ? "" : m.group(1), m.group(2)});
            }
        }
        List<Cobertura.MetodoCobertura> r = new ArrayList<>();
        for (int i = 0; i < inicios.size(); i++) {
            int inicio = inicios.get(i);
            int fim = i + 1 < inicios.size() ? inicios.get(i + 1) - 1 : linhas.length;
            int total = 0;
            int exec = 0;
            for (int l = inicio; l <= fim; l++) {
                boolean c = cobertas.contains(l);
                if (c || naoCobertas.contains(l)) {
                    total++;
                    if (c) {
                        exec++;
                    }
                }
            }
            if (total > 0) {
                String[] n = nomes.get(inicio);
                r.add(new Cobertura.MetodoCobertura(n[0], n[1], inicio, total, exec));
            }
        }
        return r;
    }
}
