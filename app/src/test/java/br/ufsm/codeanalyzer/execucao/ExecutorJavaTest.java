package br.ufsm.codeanalyzer.execucao;

import br.ufsm.codeanalyzer.Configuracoes;
import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.entrada.EntradaProjeto;
import br.ufsm.codeanalyzer.linguagem.Linguagem;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ExecutorJavaTest {

    static final String CALCULADORA = """
            package app.util;

            public class Calculadora {
                public int dividir(int a, int b) {
                    if (b == 0) {
                        throw new IllegalArgumentException("divisor zero");
                    }
                    return a / b;
                }

                public int maximo(int a, int b) {
                    return a > b ? a : b;
                }

                public String nunca() {
                    return "nunca chamado";
                }
            }
            """;

    static final String TESTE_OK = """
            package app.util;

            import org.junit.jupiter.api.Test;
            import static org.junit.jupiter.api.Assertions.*;

            class CalculadoraTest {
                // Verifica a divisão inteira comum
                @Test
                void divide() {
                    assertEquals(2, new Calculadora().dividir(4, 2));
                }

                @Test
                void divisorZero() {
                    assertThrows(IllegalArgumentException.class, () -> new Calculadora().dividir(1, 0));
                }

                @Test
                void maximo() {
                    assertEquals(3, new Calculadora().maximo(3, 1));
                }
            }
            """;

    static ExecutorJava executor;
    static final ArquivoFonte ALVO = new ArquivoFonte("src/main/java/app/util/Calculadora.java", Linguagem.JAVA, CALCULADORA);

    @TempDir
    Path dir;

    @BeforeAll
    static void preparar() {
        executor = new ExecutorJava(new FerramentasJava(), Configuracoes.com(Duration.ofSeconds(60), 3));
        assumeTrue(executor.disponivel(), "JDK/JARs do JUnit indisponíveis");
    }

    private static EntradaProjeto projeto(ArquivoFonte... fontes) {
        return new EntradaProjeto(List.of(fontes), List.of(fontes[0]), List.of());
    }

    @Test
    void aprovaEMedeCoberturaDeLinhasRamosEMetodos() {
        ResultadoExecucao r = executor.executar(dir, projeto(ALVO), ALVO, TESTE_OK);

        assertThat(r.situacao()).as(r.saida()).isEqualTo(Situacao.APROVADO);
        assertThat(r.testesExecutados()).isEqualTo(3);
        assertThat(r.testesFalharam()).isZero();
        Cobertura c = r.cobertura();
        assertThat(c).isNotNull();
        assertThat(c.linhasNaoCobertas()).contains(16); // return "nunca chamado"
        assertThat(c.linhasCobertas()).contains(6, 8);
        assertThat(c.linhasParciais()).contains(12);    // a > b ? a : b — só um lado
        assertThat(c.totalRamos()).isEqualTo(4);
        assertThat(c.ramosExecutados()).isEqualTo(3);
        assertThat(c.metodos()).extracting(Cobertura.MetodoCobertura::nome).contains("dividir", "maximo", "nunca");
        assertThat(c.percentualMetodos()).isLessThan(100.0);
    }

    @Test
    void reprovaQuandoUmaAsserçãoFalha() {
        String teste = TESTE_OK.replace("assertEquals(3, new Calculadora().maximo(3, 1))", "assertEquals(1, new Calculadora().maximo(3, 1))");
        ResultadoExecucao r = executor.executar(dir, projeto(ALVO), ALVO, teste);

        assertThat(r.situacao()).isEqualTo(Situacao.REPROVADO);
        assertThat(r.testesExecutados()).isEqualTo(3);
        assertThat(r.testesFalharam()).isEqualTo(1);
        assertThat(r.saida()).contains("expected: <1> but was: <3>");
        assertThat(r.situacao().corrigivel()).isTrue();
    }

    @Test
    void informaErroDeCompilacaoDoTesteComALinha() {
        String teste = TESTE_OK.replace("new Calculadora().maximo(3, 1)", "new Calculadora().minimo(3, 1)");
        ResultadoExecucao r = executor.executar(dir, projeto(ALVO), ALVO, teste);

        assertThat(r.situacao()).isEqualTo(Situacao.ERRO_COMPILACAO);
        assertThat(r.saida()).contains("CalculadoraTest.java:20").contains("minimo");
    }

    @Test
    void codigoQueNaoCompilaNaoEhCorrigivel() {
        ArquivoFonte quebrado = new ArquivoFonte("Quebrado.java", Linguagem.JAVA,
                "import org.springframework.stereotype.Service;\n@Service public class Quebrado {}\n");
        ResultadoExecucao r = executor.executar(dir, projeto(quebrado), quebrado, "class QuebradoTest {}");

        assertThat(r.situacao()).isEqualTo(Situacao.FONTE_NAO_COMPILA);
        assertThat(r.situacao().corrigivel()).isFalse();
    }

    @Test
    void compilaSomenteOAlvoQuandoOutroArquivoDoProjetoNaoCompila() {
        ArquivoFonte outro = new ArquivoFonte("src/main/java/app/Outro.java", Linguagem.JAVA,
                "package app; import lombok.Data; @Data public class Outro {}");
        ResultadoExecucao r = executor.executar(dir, new EntradaProjeto(List.of(ALVO, outro), List.of(ALVO), List.of()),
                ALVO, TESTE_OK);

        assertThat(r.situacao()).as(r.saida()).isEqualTo(Situacao.APROVADO);
    }

    @Test
    void aceitaMockitoEClassesNoPacotePadrao() {
        ArquivoFonte servico = new ArquivoFonte("Servico.java", Linguagem.JAVA, """
                import java.util.function.Supplier;
                public class Servico {
                    private final Supplier<String> fonte;
                    public Servico(Supplier<String> fonte) { this.fonte = fonte; }
                    public String saudar() { return "Olá, " + fonte.get(); }
                }
                """);
        String teste = """
                import org.junit.jupiter.api.Test;
                import org.junit.jupiter.api.extension.ExtendWith;
                import org.mockito.Mock;
                import org.mockito.junit.jupiter.MockitoExtension;
                import java.util.function.Supplier;
                import static org.junit.jupiter.api.Assertions.assertEquals;
                import static org.mockito.Mockito.when;

                @ExtendWith(MockitoExtension.class)
                public class ServicoTest {
                    @Mock Supplier<String> fonte;

                    @Test
                    void sauda() {
                        when(fonte.get()).thenReturn("Ana");
                        assertEquals("Olá, Ana", new Servico(fonte).saudar());
                    }
                }
                """;
        ResultadoExecucao r = executor.executar(dir, projeto(servico), servico, teste);

        assertThat(r.situacao()).as(r.saida()).isEqualTo(Situacao.APROVADO);
        assertThat(r.cobertura().percentualLinhas()).isEqualTo(100.0);
    }

    @Test
    void interrompeTestesQueNaoTerminam() {
        ExecutorJava rapido = new ExecutorJava(new FerramentasJava(), Configuracoes.com(Duration.ofSeconds(5), 1));
        String teste = TESTE_OK.replace("assertEquals(2, new Calculadora().dividir(4, 2));", "while (true) { Thread.onSpinWait(); }");
        ResultadoExecucao r = rapido.executar(dir, projeto(ALVO), ALVO, teste);

        assertThat(r.situacao()).isEqualTo(Situacao.TEMPO_ESGOTADO);
    }

    @Test
    void detectaClasseSemTestes() {
        ResultadoExecucao r = executor.executar(dir, projeto(ALVO), ALVO,
                "package app.util;\npublic class CalculadoraTest { void nada() {} }\n");

        assertThat(r.situacao()).isEqualTo(Situacao.REPROVADO);
        assertThat(r.testesExecutados()).isZero();
        assertThat(r.saida()).contains("Nenhum teste");
    }
}
