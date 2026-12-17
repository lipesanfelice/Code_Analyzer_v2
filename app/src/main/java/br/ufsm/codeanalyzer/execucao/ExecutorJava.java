package br.ufsm.codeanalyzer.execucao;

import br.ufsm.codeanalyzer.config.AppProperties;
import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.entrada.EntradaProjeto;
import br.ufsm.codeanalyzer.linguagem.ConvencoesTeste;
import br.ufsm.codeanalyzer.linguagem.Linguagem;
import org.jacoco.core.analysis.Analyzer;
import org.jacoco.core.analysis.CoverageBuilder;
import org.jacoco.core.analysis.IClassCoverage;
import org.jacoco.core.analysis.ICounter;
import org.jacoco.core.analysis.IMethodCoverage;
import org.jacoco.core.analysis.ISourceFileCoverage;
import org.jacoco.core.tools.ExecFileLoader;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Executa testes JUnit 5 gerados para código Java.
 *
 * <ol>
 *   <li>Compila o código enviado em memória (javax.tools). Se o projeto inteiro não compilar
 *       (ex.: depende de bibliotecas externas), tenta compilar apenas o arquivo testado.</li>
 *   <li>Compila o teste com JUnit 5 e Mockito no classpath.</li>
 *   <li>Executa o JUnit Console em um processo separado, com o agente do JaCoCo e tempo limite.</li>
 *   <li>Lê o relatório XML do JUnit e calcula a cobertura do arquivo testado com o JaCoCo.</li>
 * </ol>
 */
@Component
public class ExecutorJava implements ExecutorTestes {

    private static final int MAX_ERROS_COMPILACAO = 25;

    private final FerramentasJava ferramentas;
    private final AppProperties.Execucao config;

    public ExecutorJava(FerramentasJava ferramentas, AppProperties props) {
        this.ferramentas = ferramentas;
        this.config = props.execucao();
    }

    @Override
    public Linguagem linguagem() {
        return Linguagem.JAVA;
    }

    @Override
    public boolean disponivel() {
        return ferramentas.disponivel();
    }

    @Override
    public String ferramenta() {
        return "JUnit 5 + Mockito + JaCoCo";
    }

    @Override
    public ResultadoExecucao executar(Path diretorio, EntradaProjeto projeto, ArquivoFonte alvo, String codigoTeste,
                                      List<String> selecao) {
        FerramentasJava.Ferramentas f = ferramentas.obter();
        if (f == null || ToolProvider.getSystemJavaCompiler() == null) {
            return ResultadoExecucao.naoExecutado("Compilador Java (JDK) ou JARs do JUnit indisponíveis neste servidor.");
        }
        try {
            Path classes = Files.createDirectories(diretorio.resolve("classes"));
            Path classesTeste = Files.createDirectories(diretorio.resolve("test-classes"));

            // 1. Código do usuário
            List<ArquivoFonte> javas = projeto.fontes().stream().filter(a -> a.linguagem() == Linguagem.JAVA).toList();
            Path dirFontes = diretorio.resolve("src");
            Compilacao fontes = compilar(diretorio, dirFontes, javas.isEmpty() ? List.of(alvo) : javas, classes, List.of());
            if (!fontes.ok() && javas.size() > 1) {
                Arquivos.apagar(classes);
                Files.createDirectories(classes);
                Compilacao somenteAlvo = compilar(diretorio, diretorio.resolve("src-alvo"), List.of(alvo), classes, List.of());
                fontes = somenteAlvo.ok() ? somenteAlvo : fontes;
            }
            if (!fontes.ok()) {
                return new ResultadoExecucao(Situacao.FONTE_NAO_COMPILA,
                        "O código enviado não compila (dependências externas não são suportadas):\n" + fontes.erros(),
                        null, null, null);
            }

            // 2. Teste gerado
            String pacoteTeste = ConvencoesTeste.pacote(codigoTeste, Linguagem.JAVA).orElse(null);
            String nomeArquivo = ConvencoesTeste.nomeArquivoTeste(alvo, codigoTeste);
            String classeTeste = nomeArquivo.substring(0, nomeArquivo.length() - ".java".length());
            String relativoTeste = (pacoteTeste == null ? "" : pacoteTeste.replace('.', '/') + "/") + nomeArquivo;
            ArquivoFonte teste = new ArquivoFonte(relativoTeste, Linguagem.JAVA, codigoTeste);

            List<Path> classpathTeste = new ArrayList<>();
            classpathTeste.add(classes);
            classpathTeste.add(f.junitConsole());
            classpathTeste.addAll(f.bibliotecas());
            Compilacao compTeste = compilar(diretorio, diretorio.resolve("test"), List.of(teste), classesTeste, classpathTeste);
            if (!compTeste.ok()) {
                return new ResultadoExecucao(Situacao.ERRO_COMPILACAO, compTeste.erros(), null, null, null);
            }

            // 3. Execução
            Path relatorios = diretorio.resolve("relatorios");
            Path exec = diretorio.resolve("jacoco.exec");
            List<Path> classpathExecucao = new ArrayList<>(List.of(classesTeste, classes));
            classpathExecucao.addAll(f.bibliotecas());
            String fqn = (pacoteTeste == null ? "" : pacoteTeste + ".") + classeTeste;
            List<String> comando = new ArrayList<>(List.of(
                    f.java().toString(),
                    "-Xmx512m",
                    "-XX:+EnableDynamicAgentLoading",
                    "-Dfile.encoding=UTF-8",
                    "-Djava.awt.headless=true",
                    "-javaagent:" + f.agenteJacoco() + "=destfile=" + exec + ",append=false",
                    "-jar", f.junitConsole().toString(),
                    "execute",
                    "--class-path", juntar(classpathExecucao),
                    "--reports-dir", relatorios.toString(),
                    "--disable-banner",
                    "--disable-ansi-colors",
                    "--details=tree",
                    "--details-theme=ascii"));
            if (selecao.isEmpty()) {
                comando.addAll(List.of("--select-class", fqn));
            } else {
                // O id de cada caso é "classe#metodo(tipos)", exatamente o formato do seletor do JUnit
                selecao.forEach(id -> comando.addAll(List.of("--select-method", id)));
            }
            ProcessoExterno.Saida saida = ProcessoExterno.executar(comando, diretorio, Map.of(),
                    config.timeout(), config.maxSaidaCaracteres());
            if (saida.tempoEsgotado()) {
                return new ResultadoExecucao(Situacao.TEMPO_ESGOTADO, "Os testes excederam o tempo limite de "
                        + config.timeout().toSeconds() + "s (possível laço infinito ou espera por entrada).\n" + saida.texto(),
                        null, null, null);
            }

            Optional<RelatorioJunit.Contagem> contagem = RelatorioJunit.ler(relatorios);
            Cobertura cobertura = calcularCobertura(exec, classes, alvo);
            if (contagem.isEmpty()) {
                return new ResultadoExecucao(Situacao.REPROVADO,
                        "O JUnit terminou sem gerar relatório (o código chamou System.exit?).\n" + saida.texto(),
                        null, null, cobertura);
            }
            List<CasoTeste> casos = casos(RelatorioJunit.casos(relatorios));
            int executados = contagem.get().executados();
            int falhas = contagem.get().falhas();
            if (executados == 0) {
                String motivo = selecao.isEmpty()
                        ? "Nenhum teste foi encontrado na classe " + fqn + " (faltou @Test?).\n"
                        : "Nenhum dos testes selecionados foi encontrado.\n";
                return new ResultadoExecucao(Situacao.REPROVADO, motivo + saida.texto(), 0, 0, cobertura, casos);
            }
            Situacao situacao = falhas == 0 && saida.codigoSaida() == 0 ? Situacao.APROVADO : Situacao.REPROVADO;
            return new ResultadoExecucao(situacao, saida.texto(), executados, falhas, cobertura, casos);
        } catch (IOException e) {
            return ResultadoExecucao.naoExecutado("Falha ao preparar a execução: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ casos de teste

    private static final java.util.regex.Pattern INVOCACAO = java.util.regex.Pattern.compile("\\[\\d+]$");

    /**
     * Converte os casos do relatório do JUnit. O id é {@code classe#metodo(tipos)}: o sufixo
     * {@code [n]} das invocações de testes parametrizados é removido, pois o JUnit seleciona o método.
     */
    static List<CasoTeste> casos(List<RelatorioJunit.Caso> relatorio) {
        List<CasoTeste> r = new ArrayList<>();
        for (RelatorioJunit.Caso c : relatorio) {
            String metodo = INVOCACAO.matcher(c.nome()).replaceFirst("");
            String classe = c.classe();
            String grupo = classe.substring(classe.lastIndexOf('.') + 1).replace("$", " › ");
            r.add(new CasoTeste(classe + "#" + metodo, nomeExibido(c), grupo, c.status(),
                    c.segundos() == null ? null : c.segundos() * 1000, c.mensagem()));
        }
        return r;
    }

    /** Usa o {@code @DisplayName} registrado pelo JUnit na saída do caso, quando existe. */
    private static String nomeExibido(RelatorioJunit.Caso c) {
        String saida = c.saidaSistema() == null ? "" : c.saidaSistema();
        for (String linha : saida.split("\n")) {
            if (linha.startsWith("display-name: ")) {
                String[] partes = linha.substring("display-name: ".length()).strip().split(" > ");
                if (INVOCACAO.matcher(c.nome()).find() && partes.length >= 2) {
                    return partes[partes.length - 2] + " " + partes[partes.length - 1];
                }
                return partes[partes.length - 1];
            }
        }
        return c.nome();
    }

    // ------------------------------------------------------------------ compilação

    record Compilacao(boolean ok, String erros) {
    }

    private Compilacao compilar(Path raiz, Path dirFontes, List<ArquivoFonte> arquivos, Path destino,
                                List<Path> classpath) throws IOException {
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        List<Path> caminhos = new ArrayList<>();
        for (ArquivoFonte a : arquivos) {
            caminhos.add(Arquivos.escrever(dirFontes, a.caminho(), a.conteudo()));
        }
        DiagnosticCollector<JavaFileObject> diagnosticos = new DiagnosticCollector<>();
        List<String> opcoes = new ArrayList<>(List.of(
                "-d", destino.toString(), "-g", "-proc:none", "-encoding", "UTF-8", "-nowarn", "-Xlint:none",
                "-implicit:class"));
        // Classpath sempre explícito: sem ele o javac usaria o classpath da própria aplicação
        opcoes.add("-cp");
        opcoes.add(classpath.isEmpty() ? destino.toString() : juntar(classpath));
        StringWriter saida = new StringWriter();
        boolean ok;
        try (StandardJavaFileManager fm = javac.getStandardFileManager(diagnosticos, Locale.ROOT, StandardCharsets.UTF_8)) {
            ok = javac.getTask(saida, fm, diagnosticos, opcoes, null, fm.getJavaFileObjectsFromPaths(caminhos)).call();
        } catch (RuntimeException e) {
            return new Compilacao(false, "Erro interno do compilador: " + e);
        }
        if (ok) {
            return new Compilacao(true, "");
        }
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Diagnostic<? extends JavaFileObject> d : diagnosticos.getDiagnostics()) {
            if (d.getKind() != Diagnostic.Kind.ERROR) {
                continue;
            }
            if (++n > MAX_ERROS_COMPILACAO) {
                sb.append("… (mais erros omitidos)\n");
                break;
            }
            String arquivo = d.getSource() == null ? "?" : relativo(dirFontes, d.getSource().toUri());
            sb.append(arquivo).append(':').append(d.getLineNumber());
            if (d.getColumnNumber() > 0) {
                sb.append(':').append(d.getColumnNumber());
            }
            sb.append(": erro: ")
                    .append(d.getMessage(Locale.ROOT)).append('\n');
            linhaDoErro(d).ifPresent(l -> sb.append("    ").append(l.strip()).append('\n'));
        }
        if (sb.isEmpty()) {
            sb.append(saida);
        }
        return new Compilacao(false, sb.toString());
    }

    private static Optional<String> linhaDoErro(Diagnostic<? extends JavaFileObject> d) {
        if (d.getSource() == null || d.getLineNumber() <= 0) {
            return Optional.empty();
        }
        try {
            String[] linhas = d.getSource().getCharContent(true).toString().split("\n", -1);
            int i = (int) d.getLineNumber() - 1;
            return i < linhas.length ? Optional.of(linhas[i]) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /** Caminho do arquivo relativo à pasta das fontes; pela URI, que no Windows vira C:\\... corretamente. */
    private static String relativo(Path base, URI arquivo) {
        try {
            return base.toAbsolutePath().relativize(Path.of(arquivo).toAbsolutePath()).toString().replace('\\', '/');
        } catch (RuntimeException e) {
            return arquivo.getPath();
        }
    }

    private static String juntar(List<Path> caminhos) {
        return String.join(File.pathSeparator, caminhos.stream().map(Path::toString).toList());
    }

    // ------------------------------------------------------------------ resultados

    /** Cobertura do arquivo testado, a partir do arquivo de execução do JaCoCo. */
    static Cobertura calcularCobertura(Path exec, Path classes, ArquivoFonte alvo) {
        if (!Files.isRegularFile(exec)) {
            return null;
        }
        try {
            ExecFileLoader carregador = new ExecFileLoader();
            carregador.load(exec.toFile());
            CoverageBuilder construtor = new CoverageBuilder();
            new Analyzer(carregador.getExecutionDataStore(), construtor).analyzeAll(classes.toFile());

            String pacote = ConvencoesTeste.pacote(alvo.conteudo(), Linguagem.JAVA).orElse("").replace('.', '/');
            ISourceFileCoverage fonte = construtor.getSourceFiles().stream()
                    .filter(s -> s.getPackageName().equals(pacote) && s.getName().equals(alvo.nome()))
                    .findFirst().orElse(null);
            if (fonte == null) {
                return null;
            }
            List<Integer> cobertas = new ArrayList<>();
            List<Integer> parciais = new ArrayList<>();
            List<Integer> naoCobertas = new ArrayList<>();
            for (int l = fonte.getFirstLine(); l >= 0 && l <= fonte.getLastLine(); l++) {
                switch (fonte.getLine(l).getStatus()) {
                    case ICounter.FULLY_COVERED -> cobertas.add(l);
                    case ICounter.PARTLY_COVERED -> parciais.add(l);
                    case ICounter.NOT_COVERED -> naoCobertas.add(l);
                    default -> { /* linha sem código */ }
                }
            }
            List<Cobertura.MetodoCobertura> metodos = new ArrayList<>();
            for (IClassCoverage classe : construtor.getClasses()) {
                if (!classe.getPackageName().equals(pacote) || !alvo.nome().equals(classe.getSourceFileName())) {
                    continue;
                }
                String nomeClasse = classe.getName().substring(classe.getName().lastIndexOf('/') + 1);
                for (IMethodCoverage m : classe.getMethods()) {
                    if (m.getLineCounter().getTotalCount() == 0) {
                        continue;
                    }
                    metodos.add(new Cobertura.MetodoCobertura(nomeClasse, nomeMetodo(m.getName(), nomeClasse),
                            m.getFirstLine(), m.getLineCounter().getTotalCount(), m.getLineCounter().getCoveredCount()));
                }
            }
            metodos.sort((a, b) -> Integer.compare(a.linha(), b.linha()));
            return new Cobertura(
                    fonte.getLineCounter().getTotalCount(), fonte.getLineCounter().getCoveredCount(),
                    fonte.getBranchCounter().getTotalCount(), fonte.getBranchCounter().getCoveredCount(),
                    metodos.size(), (int) metodos.stream().filter(m -> m.linhasExecutadas() > 0).count(),
                    cobertas, parciais, naoCobertas, metodos);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String nomeMetodo(String nome, String classe) {
        return switch (nome) {
            case "<init>" -> classe + " (construtor)";
            case "<clinit>" -> "(inicialização estática)";
            default -> nome;
        };
    }
}
