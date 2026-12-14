package br.ufsm.codeanalyzer.execucao;

import br.ufsm.codeanalyzer.config.AppProperties;
import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.entrada.EntradaProjeto;
import br.ufsm.codeanalyzer.linguagem.ConvencoesTeste;
import br.ufsm.codeanalyzer.linguagem.Linguagem;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Executa testes pytest gerados para código Python. Quando o pacote {@code coverage} está
 * instalado, mede também a cobertura de linhas, ramos e funções.
 */
@Component
public class ExecutorPython implements ExecutorTestes {

    private static final String SCRIPT_SINTAXE =
            "import ast,sys\nast.parse(open(sys.argv[1],encoding='utf-8').read(),sys.argv[1])";

    private final AppProperties.Execucao config;
    private final ObjectMapper json;
    /** Comando do interpretador com pytest (python3 ou python); null se indisponível. */
    private final Deteccao<String> interpretador;
    private final Deteccao<Boolean> coverage;

    public ExecutorPython(AppProperties props, ObjectMapper json) {
        this.config = props.execucao();
        this.json = json;
        this.interpretador = new Deteccao<>(ExecutorPython::detectarInterpretador);
        this.coverage = new Deteccao<>(() -> interpretador.obter() != null && ProcessoExterno.comandoDisponivel(
                List.of(interpretador.obter(), "-c", "import coverage"), Path.of(System.getProperty("java.io.tmpdir"))));
    }

    private static String detectarInterpretador() {
        Path tmp = Path.of(System.getProperty("java.io.tmpdir"));
        for (String candidato : List.of("python3", "python")) {
            if (ProcessoExterno.comandoDisponivel(List.of(candidato, "-m", "pytest", "--version"), tmp)) {
                return candidato;
            }
        }
        return null;
    }

    @Override
    public Linguagem linguagem() {
        return Linguagem.PYTHON;
    }

    @Override
    public boolean disponivel() {
        return interpretador.obter() != null;
    }

    @Override
    public String ferramenta() {
        return Boolean.TRUE.equals(coverage.obter()) ? "pytest + coverage.py" : "pytest";
    }

    @Override
    public ResultadoExecucao executar(Path diretorio, EntradaProjeto projeto, ArquivoFonte alvo, String codigoTeste,
                                      List<String> selecao) {
        String python = interpretador.obter();
        if (python == null) {
            return ResultadoExecucao.naoExecutado("Python com pytest não está instalado neste servidor.");
        }
        try {
            Arquivos.escreverFontes(diretorio, projeto.fontes().stream().filter(f -> f.linguagem() == Linguagem.PYTHON).toList());
            Path arquivoAlvo = Arquivos.escrever(diretorio, alvo.caminho(), alvo.conteudo());
            String relativoTeste = Arquivos.irmao(alvo, ConvencoesTeste.nomeArquivoTeste(alvo, codigoTeste));
            Arquivos.escrever(diretorio, relativoTeste, codigoTeste);

            ProcessoExterno.Saida sintaxe = ProcessoExterno.executar(
                    List.of(python, "-c", SCRIPT_SINTAXE, arquivoAlvo.toString()), diretorio, Map.of(),
                    config.timeout(), config.maxSaidaCaracteres());
            if (!sintaxe.ok()) {
                return new ResultadoExecucao(Situacao.FONTE_NAO_COMPILA,
                        "O código enviado tem erro de sintaxe:\n" + sintaxe.texto(), null, null, null);
            }

            boolean medirCobertura = Boolean.TRUE.equals(coverage.obter());
            Path relatorio = diretorio.resolve("relatorio-pytest.xml");
            List<String> comando = new ArrayList<>(List.of(python, "-m"));
            if (medirCobertura) {
                comando.addAll(List.of("coverage", "run", "--branch", "--data-file=.coverage", "-m"));
            }
            comando.add("pytest");
            // Os ids dos casos são node ids do pytest ("arquivo::Classe::teste")
            comando.addAll(selecao.isEmpty() ? List.of(relativoTeste) : selecao);
            comando.addAll(List.of("--rootdir=" + diretorio.toAbsolutePath(), "-p", "no:cacheprovider", "--color=no",
                    "-o", "console_output_style=classic", "-o", "junit_family=xunit2", "--junitxml=" + relatorio, "-rfE"));
            String pythonPath = diretorio.resolve(alvo.diretorio()).toAbsolutePath() + File.pathSeparator + diretorio.toAbsolutePath();
            ProcessoExterno.Saida saida = ProcessoExterno.executar(comando, diretorio, Map.of("PYTHONPATH", pythonPath),
                    config.timeout(), config.maxSaidaCaracteres());
            if (saida.tempoEsgotado()) {
                return new ResultadoExecucao(Situacao.TEMPO_ESGOTADO, "Os testes excederam o tempo limite de "
                        + config.timeout().toSeconds() + "s.\n" + saida.texto(), null, null, null);
            }
            Cobertura cobertura = medirCobertura ? lerCobertura(python, diretorio, arquivoAlvo) : null;
            Optional<RelatorioJunit.Contagem> contagem = RelatorioJunit.ler(relatorio);
            Integer executados = contagem.map(RelatorioJunit.Contagem::executados).orElse(null);
            Integer falhas = contagem.map(RelatorioJunit.Contagem::falhas).orElse(null);
            // Códigos de saída do pytest: 0 ok, 1 falhas, 2 interrompido/erro de coleta, 3 erro interno, 4 uso, 5 sem testes
            Situacao situacao = switch (saida.codigoSaida()) {
                case 0 -> Situacao.APROVADO;
                case 1, 5 -> Situacao.REPROVADO;
                default -> Situacao.ERRO_COMPILACAO;
            };
            String texto = saida.codigoSaida() == 5 ? "Nenhum teste foi encontrado (funções devem começar com test_).\n" + saida.texto() : saida.texto();
            if (saida.codigoSaida() == 4 && !selecao.isEmpty()) {
                situacao = Situacao.REPROVADO; // node id inexistente
                texto = "Algum dos testes selecionados não foi encontrado.\n" + saida.texto();
            }
            return new ResultadoExecucao(situacao, texto, executados, falhas, cobertura,
                    casos(RelatorioJunit.casos(relatorio), relativoTeste));
        } catch (IOException e) {
            return ResultadoExecucao.naoExecutado("Falha ao preparar a execução: " + e.getMessage());
        }
    }

    /**
     * Converte os casos do relatório. O {@code classname} do pytest é o caminho do módulo com
     * pontos seguido das classes; o id é o node id ({@code pasta/test_x.py::Classe::test_y[param]}).
     */
    static List<CasoTeste> casos(List<RelatorioJunit.Caso> relatorio, String relativoTeste) {
        String modulo = relativoTeste.replaceFirst("\\.py$", "").replace('/', '.');
        List<CasoTeste> r = new ArrayList<>();
        for (RelatorioJunit.Caso c : relatorio) {
            String classes = "";
            if (c.classe().startsWith(modulo + ".")) {
                classes = c.classe().substring(modulo.length() + 1);
            }
            String id = relativoTeste + "::" + (classes.isEmpty() ? "" : classes.replace(".", "::") + "::") + c.nome();
            r.add(new CasoTeste(id, c.nome(), classes.replace(".", " › "), c.status(),
                    c.segundos() == null ? null : c.segundos() * 1000, c.mensagem()));
        }
        return r;
    }

    private Cobertura lerCobertura(String python, Path diretorio, Path arquivoAlvo) {
        try {
            Path saidaJson = diretorio.resolve("cobertura.json");
            ProcessoExterno.Saida s = ProcessoExterno.executar(List.of(python, "-m", "coverage", "json",
                            "--data-file=.coverage", "-o", saidaJson.toString(), "--include=" + arquivoAlvo),
                    diretorio, Map.of(), config.timeout(), config.maxSaidaCaracteres());
            if (!s.ok() || !Files.isRegularFile(saidaJson)) {
                return null;
            }
            return converterCoberturaJson(json.readTree(saidaJson.toFile()));
        } catch (IOException e) {
            return null;
        }
    }

    /** Converte o JSON do coverage.py (um único arquivo incluído) em {@link Cobertura}. */
    static Cobertura converterCoberturaJson(JsonNode raiz) {
        Iterator<JsonNode> arquivos = raiz.path("files").elements();
        if (!arquivos.hasNext()) {
            return null;
        }
        JsonNode arquivo = arquivos.next();
        Set<Integer> executadas = inteiros(arquivo.path("executed_lines"));
        Set<Integer> naoExecutadas = inteiros(arquivo.path("missing_lines"));
        // Linhas executadas com algum ramo não percorrido são parciais
        Set<Integer> comRamoPerdido = new HashSet<>();
        for (JsonNode ramo : arquivo.path("missing_branches")) {
            if (ramo.isArray() && ramo.size() > 0) {
                comRamoPerdido.add(ramo.get(0).asInt());
            }
        }
        Set<Integer> parciais = new HashSet<>(executadas);
        parciais.retainAll(comRamoPerdido);
        Set<Integer> naoCobertas = new HashSet<>(naoExecutadas);
        naoCobertas.addAll(parciais);

        JsonNode resumo = arquivo.path("summary");
        List<Cobertura.MetodoCobertura> metodos = new ArrayList<>();
        for (Map.Entry<String, JsonNode> e : arquivo.path("functions").properties()) {
            if (e.getKey().isEmpty()) {
                continue; // código no nível do módulo
            }
            Set<Integer> exec = inteiros(e.getValue().path("executed_lines"));
            Set<Integer> faltando = inteiros(e.getValue().path("missing_lines"));
            int primeira = Stream.concat(exec.stream(), faltando.stream()).mapToInt(Integer::intValue).min().orElse(0);
            int ponto = e.getKey().lastIndexOf('.');
            String classe = ponto < 0 ? "" : e.getKey().substring(0, ponto);
            String nome = ponto < 0 ? e.getKey() : e.getKey().substring(ponto + 1);
            metodos.add(new Cobertura.MetodoCobertura(classe, nome, primeira, exec.size() + faltando.size(), exec.size()));
        }
        metodos.sort((a, b) -> Integer.compare(a.linha(), b.linha()));
        return Cobertura.dasLinhas(executadas, naoCobertas,
                resumo.path("num_branches").asInt(0), resumo.path("covered_branches").asInt(0), metodos);
    }

    private static Set<Integer> inteiros(JsonNode lista) {
        Set<Integer> r = new HashSet<>();
        lista.forEach(n -> r.add(n.asInt()));
        return r;
    }
}
