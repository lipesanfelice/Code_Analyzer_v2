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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Executa testes gerados para JavaScript com o executor nativo do Node.js ({@code node --test}),
 * sem nenhuma dependência npm. A partir do Node 22 a cobertura é medida em formato LCOV.
 */
@Component
public class ExecutorJavaScript implements ExecutorTestes {

    private static final Set<String> EXTENSOES = Set.of("js", "mjs", "cjs");
    private static final Pattern ESM = Pattern.compile("(?m)^\\s*(?:import\\s[^(]|import\\s*['\"{*]|export\\s)");
    private static final Pattern TOTAL = Pattern.compile("(?m)^# (tests|pass|fail|cancelled|skipped|todo) (\\d+)");
    private static final Pattern VERSAO = Pattern.compile("v(\\d+)\\.");

    private final AppProperties.Execucao config;
    /** Versão principal do Node.js (0 se não instalado). */
    private final Deteccao<Integer> versaoNode;

    public ExecutorJavaScript(AppProperties props) {
        this.config = props.execucao();
        this.versaoNode = new Deteccao<>(ExecutorJavaScript::detectarVersao);
    }

    private static Integer detectarVersao() {
        try {
            ProcessoExterno.Saida s = ProcessoExterno.executar(List.of("node", "--version"),
                    Path.of(System.getProperty("java.io.tmpdir")), Map.of(), java.time.Duration.ofSeconds(20), 1000);
            Matcher m = VERSAO.matcher(s.texto());
            return s.ok() && m.find() ? Integer.parseInt(m.group(1)) : 0;
        } catch (IOException e) {
            return 0;
        }
    }

    @Override
    public Linguagem linguagem() {
        return Linguagem.JAVASCRIPT;
    }

    @Override
    public boolean aceita(ArquivoFonte alvo) {
        String nome = alvo.nome().toLowerCase(Locale.ROOT);
        return alvo.linguagem() == Linguagem.JAVASCRIPT && EXTENSOES.contains(nome.substring(nome.lastIndexOf('.') + 1));
    }

    @Override
    public boolean disponivel() {
        return versaoNode.obter() >= 18;
    }

    private boolean medeCobertura() {
        return versaoNode.obter() >= 22;
    }

    @Override
    public String ferramenta() {
        return medeCobertura() ? "node:test + cobertura nativa (LCOV)" : "node:test";
    }

    @Override
    public ResultadoExecucao executar(Path diretorio, EntradaProjeto projeto, ArquivoFonte alvo, String codigoTeste) {
        if (!disponivel()) {
            return ResultadoExecucao.naoExecutado("Node.js 18 ou superior não está instalado neste servidor.");
        }
        try {
            Arquivos.escreverFontes(diretorio, projeto.fontes().stream().filter(this::aceita).toList());
            Path arquivoAlvo = Arquivos.escrever(diretorio, alvo.caminho(), alvo.conteudo());
            String relativoTeste = Arquivos.irmao(alvo, ConvencoesTeste.nomeArquivoTeste(alvo, codigoTeste));
            Arquivos.escrever(diretorio, relativoTeste, codigoTeste);
            if (usaModulosEs(alvo)) {
                Files.writeString(diretorio.resolve("package.json"), "{\n  \"type\": \"module\"\n}\n", StandardCharsets.UTF_8);
            }

            ProcessoExterno.Saida sintaxe = ProcessoExterno.executar(List.of("node", "--check", arquivoAlvo.toString()),
                    diretorio, Map.of(), config.timeout(), config.maxSaidaCaracteres());
            if (!sintaxe.ok()) {
                return new ResultadoExecucao(Situacao.FONTE_NAO_COMPILA,
                        "O código enviado tem erro de sintaxe:\n" + sintaxe.texto(), null, null, null);
            }

            Path lcov = diretorio.resolve("lcov.info");
            List<String> comando = new ArrayList<>(List.of("node", "--test", "--test-reporter=tap", "--test-reporter-destination=stdout"));
            if (medeCobertura()) {
                comando.addAll(List.of("--experimental-test-coverage", "--test-reporter=lcov", "--test-reporter-destination=" + lcov));
            }
            comando.add(relativoTeste);
            ProcessoExterno.Saida saida = ProcessoExterno.executar(comando, diretorio, Map.of(),
                    config.timeout(), config.maxSaidaCaracteres());
            if (saida.tempoEsgotado()) {
                return new ResultadoExecucao(Situacao.TEMPO_ESGOTADO, "Os testes excederam o tempo limite de "
                        + config.timeout().toSeconds() + "s.\n" + saida.texto(), null, null, null);
            }

            Cobertura cobertura = null;
            if (Files.isRegularFile(lcov)) {
                String caminhoAlvo = arquivoAlvo.toAbsolutePath().normalize().toString().replace('\\', '/');
                cobertura = Lcov.converter(Files.readString(lcov, StandardCharsets.UTF_8),
                        sf -> sf.equals(caminhoAlvo) || caminhoAlvo.endsWith("/" + sf) || sf.endsWith("/" + alvo.caminho()));
            }
            Map<String, Integer> totais = totais(saida.texto());
            Integer testes = totais.get("tests");
            int falhas = totais.getOrDefault("fail", 0) + totais.getOrDefault("cancelled", 0);
            Integer executados = testes == null ? null : testes - totais.getOrDefault("skipped", 0) - totais.getOrDefault("todo", 0);

            Situacao situacao;
            if (saida.ok() && falhas == 0 && executados != null && executados > 0) {
                situacao = Situacao.APROVADO;
            } else if (erroDeCarregamento(saida.texto())) {
                situacao = Situacao.ERRO_COMPILACAO;
            } else {
                situacao = Situacao.REPROVADO;
            }
            return new ResultadoExecucao(situacao, saida.texto(), executados, falhas, cobertura);
        } catch (IOException e) {
            return ResultadoExecucao.naoExecutado("Falha ao preparar a execução: " + e.getMessage());
        }
    }

    /** O sistema de módulos é decidido pelo código testado; o teste deve seguir o mesmo. */
    static boolean usaModulosEs(ArquivoFonte alvo) {
        String nome = alvo.nome().toLowerCase(Locale.ROOT);
        if (nome.endsWith(".mjs") || nome.endsWith(".cjs")) {
            return false; // a extensão já define o sistema de módulos
        }
        return ESM.matcher(alvo.conteudo()).find();
    }

    static Map<String, Integer> totais(String tap) {
        Map<String, Integer> r = new java.util.HashMap<>();
        Matcher m = TOTAL.matcher(tap);
        while (m.find()) {
            r.put(m.group(1), Integer.parseInt(m.group(2)));
        }
        return r;
    }

    private static boolean erroDeCarregamento(String saida) {
        return saida.contains("SyntaxError") || saida.contains("ERR_MODULE_NOT_FOUND")
                || saida.contains("Cannot find module") || saida.contains("ReferenceError: require is not defined")
                || saida.contains("does not provide an export named");
    }
}
