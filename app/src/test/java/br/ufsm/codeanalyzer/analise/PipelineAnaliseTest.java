package br.ufsm.codeanalyzer.analise;

import br.ufsm.codeanalyzer.Configuracoes;
import br.ufsm.codeanalyzer.IaFalsa;
import br.ufsm.codeanalyzer.config.AppProperties;
import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.entrada.EntradaProjeto;
import br.ufsm.codeanalyzer.execucao.ExecutorJava;
import br.ufsm.codeanalyzer.execucao.ExecutorTestes;
import br.ufsm.codeanalyzer.execucao.FerramentasJava;
import br.ufsm.codeanalyzer.execucao.ResultadoExecucao;
import br.ufsm.codeanalyzer.execucao.Situacao;
import br.ufsm.codeanalyzer.ia.IaException;
import br.ufsm.codeanalyzer.linguagem.Linguagem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PipelineAnaliseTest {

    static final String CODIGO = """
            public class Calculadora {
                public int dividir(int a, int b) {
                    if (b == 0) throw new IllegalArgumentException("zero");
                    return a / b;
                }
            }
            """;
    static final String TESTE_QUEBRADO = """
            import org.junit.jupiter.api.Test;
            import static org.junit.jupiter.api.Assertions.*;
            public class CalculadoraTest {
                @Test void divide() { assertEquals(2, new Calculadora().divide(4, 2)); }
            }
            """;
    static final String TESTE_FALHANDO = TESTE_QUEBRADO.replace("divide(4, 2)", "dividir(4, 2)").replace("assertEquals(2", "assertEquals(3");
    static final String TESTE_OK = TESTE_QUEBRADO.replace("divide(4, 2)", "dividir(4, 2)");

    @TempDir
    Path dir;

    IaFalsa ia;
    ExecutorJava java;
    ArquivoFonte alvo = new ArquivoFonte("Calculadora.java", Linguagem.JAVA, CODIGO);

    @BeforeEach
    void preparar() {
        ia = new IaFalsa();
        java = new ExecutorJava(new FerramentasJava(), Configuracoes.padrao());
    }

    private Analise analise(ArquivoFonte... alvos) {
        return new Analise(new EntradaProjeto(List.of(alvos), List.of(alvos), List.of()), "teste", ia.descricao(), Clock.systemUTC());
    }

    private PipelineAnalise pipeline(AppProperties props, ExecutorTestes... executores) {
        return new PipelineAnalise(ia, List.of(executores), props);
    }

    @Test
    void autoHealingCorrigeOTesteAteElePassarEGuardaAsTentativas() {
        assumeTrue(java.disponivel());
        ia.codigos.addAll(List.of(TESTE_QUEBRADO, TESTE_FALHANDO, TESTE_OK));
        Analise a = analise(alvo);

        pipeline(Configuracoes.padrao(), java).processar(a, dir);

        AnaliseDto dto = a.paraDto();
        assertThat(dto.status()).isEqualTo(StatusAnalise.CONCLUIDA);
        assertThat(dto.progresso()).isEqualTo(100);
        AnaliseDto.Arquivo arq = dto.arquivos().get(0);
        assertThat(arq.etapa()).isEqualTo(EtapaArquivo.CONCLUIDO);
        assertThat(arq.tentativas()).extracting(Tentativa::situacao)
                .containsExactly(Situacao.ERRO_COMPILACAO, Situacao.REPROVADO, Situacao.APROVADO);
        assertThat(arq.execucao().situacao()).isEqualTo(Situacao.APROVADO);
        assertThat(arq.execucao().cobertura().percentualLinhas()).isGreaterThan(0);
        assertThat(arq.codigoTeste()).contains("dividir(4, 2)").doesNotContain("Aqui está");
        assertThat(arq.nomeArquivoTeste()).isEqualTo("CalculadoraTest.java");
        assertThat(arq.analise()).contains("Prioridades");
        assertThat(arq.explicacao()).contains("Lacunas");
        assertThat(ia.etapasChamadas).containsExactly("analise", "geracao", "correcao", "correcao", "explicacao");
        // a correção recebe a saída do compilador
        assertThat(ia.promptsUsuario.get(2)).contains("cannot find symbol");
        assertThat(a.eventos()).extracting(Evento::tipo).contains(Evento.Tipo.TENTATIVA, Evento.Tipo.ARQUIVO, Evento.Tipo.FIM);
        assertThat(a.eventos().get(a.eventos().size() - 1).tipo()).isEqualTo(Evento.Tipo.FIM);
    }

    @Test
    void mantemAMelhorVersaoQuandoACorrecaoPiora() {
        assumeTrue(java.disponivel());
        ia.codigos.addAll(List.of(TESTE_FALHANDO, TESTE_QUEBRADO));
        Analise a = analise(alvo);

        pipeline(Configuracoes.com(Duration.ofSeconds(60), 2), java).processar(a, dir);

        AnaliseDto.Arquivo arq = a.paraDto().arquivos().get(0);
        assertThat(arq.tentativas()).hasSize(2);
        assertThat(arq.execucao().situacao()).isEqualTo(Situacao.REPROVADO);
        assertThat(arq.codigoTeste()).contains("assertEquals(3");
    }

    @Test
    void linguagemSemExecutorGeraTesteSemExecutar() {
        ia.codigos.add("test('x', () => {})");
        ArquivoFonte ts = new ArquivoFonte("util.ts", Linguagem.TYPESCRIPT, "export const x = 1;");
        Analise a = analise(ts);

        pipeline(Configuracoes.padrao(), java).processar(a, dir);

        AnaliseDto.Arquivo arq = a.paraDto().arquivos().get(0);
        assertThat(a.status()).isEqualTo(StatusAnalise.CONCLUIDA);
        assertThat(arq.execucao().situacao()).isEqualTo(Situacao.NAO_EXECUTADO);
        assertThat(arq.execucao().saida()).contains("TypeScript");
        assertThat(arq.codigoTeste()).contains("test('x'");
        assertThat(ia.etapasChamadas).containsExactly("analise", "geracao", "explicacao");
    }

    @Test
    void erroFatalDaIaInterrompeAAnaliseInteira() {
        ia.erro = new IaException("HTTP 401 (chave de API inválida)", true, null);
        Analise a = analise(alvo, new ArquivoFonte("Outra.java", Linguagem.JAVA, "public class Outra {}"));

        pipeline(Configuracoes.padrao(), java).processar(a, dir);

        AnaliseDto dto = a.paraDto();
        assertThat(dto.status()).isEqualTo(StatusAnalise.FALHOU);
        assertThat(dto.erro()).contains("401");
        assertThat(dto.arquivos()).allSatisfy(arq -> assertThat(arq.etapa()).isEqualTo(EtapaArquivo.ERRO));
        assertThat(ia.etapasChamadas).hasSize(1);
    }

    @Test
    void erroTemporarioAfetaApenasOArquivo() {
        ExecutorTestes semExecucao = executorFixo(ResultadoExecucao.naoExecutado("x"));
        ia.erro = new IaException("HTTP 413 (requisição grande demais)");
        Analise a = analise(alvo);

        pipeline(Configuracoes.padrao(), semExecucao).processar(a, dir);

        assertThat(a.status()).isEqualTo(StatusAnalise.FALHOU); // único arquivo falhou
        assertThat(a.paraDto().arquivos().get(0).erro()).contains("413");
    }

    @Test
    void codigoQueNaoCompilaNaoGastaTentativasDeCorrecao() {
        ia.codigos.add(TESTE_OK);
        Analise a = analise(alvo);
        ExecutorTestes fonteQuebrada = executorFixo(new ResultadoExecucao(Situacao.FONTE_NAO_COMPILA, "erro", null, null, null));

        pipeline(Configuracoes.padrao(), fonteQuebrada).processar(a, dir);

        assertThat(a.paraDto().arquivos().get(0).tentativas()).hasSize(1);
        assertThat(ia.etapasChamadas).doesNotContain("correcao");
    }

    @Test
    void cancelamentoAntesDeIniciar() {
        Analise a = analise(alvo);
        a.solicitarCancelamento();

        assertThat(a.status()).isEqualTo(StatusAnalise.CANCELADA);
        assertThat(a.paraDto().arquivos().get(0).etapa()).isEqualTo(EtapaArquivo.CANCELADO);
    }

    @Test
    void pontuacaoOrdenaOsResultados() {
        ResultadoExecucao aprovado = new ResultadoExecucao(Situacao.APROVADO, "", 3, 0, null);
        ResultadoExecucao umaFalha = new ResultadoExecucao(Situacao.REPROVADO, "", 4, 1, null);
        ResultadoExecucao duasFalhas = new ResultadoExecucao(Situacao.REPROVADO, "", 4, 2, null);
        ResultadoExecucao naoCompila = new ResultadoExecucao(Situacao.ERRO_COMPILACAO, "", null, null, null);

        assertThat(PipelineAnalise.pontuacao(aprovado)).isGreaterThan(PipelineAnalise.pontuacao(umaFalha));
        assertThat(PipelineAnalise.pontuacao(umaFalha)).isGreaterThan(PipelineAnalise.pontuacao(duasFalhas));
        assertThat(PipelineAnalise.pontuacao(duasFalhas)).isGreaterThan(PipelineAnalise.pontuacao(naoCompila));
    }

    private static ExecutorTestes executorFixo(ResultadoExecucao resultado) {
        return new ExecutorTestes() {
            public Linguagem linguagem() { return Linguagem.JAVA; }
            public boolean disponivel() { return true; }
            public String ferramenta() { return "fixo"; }
            public ResultadoExecucao executar(Path d, EntradaProjeto p, ArquivoFonte a, String c, List<String> s) { return resultado; }
        };
    }
}
