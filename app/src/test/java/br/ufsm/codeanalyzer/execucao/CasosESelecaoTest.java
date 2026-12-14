package br.ufsm.codeanalyzer.execucao;

import br.ufsm.codeanalyzer.Configuracoes;
import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.entrada.EntradaProjeto;
import br.ufsm.codeanalyzer.linguagem.Linguagem;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Resultados por caso de teste e execução de testes selecionados, em cada linguagem. */
class CasosESelecaoTest {

    @TempDir
    Path dir;

    private static EntradaProjeto projeto(ArquivoFonte alvo) {
        return new EntradaProjeto(List.of(alvo), List.of(alvo), List.of());
    }

    @Nested
    class Java {
        final ExecutorJava executor = new ExecutorJava(new FerramentasJava(), Configuracoes.com(Duration.ofSeconds(60), 3));
        final ArquivoFonte alvo = new ArquivoFonte("app/Calc.java", Linguagem.JAVA,
                "package app;\n\npublic class Calc {\n    public int soma(int a, int b) { return a + b; }\n}\n");
        final String teste = """
                package app;

                import org.junit.jupiter.api.*;
                import org.junit.jupiter.params.ParameterizedTest;
                import org.junit.jupiter.params.provider.ValueSource;
                import static org.junit.jupiter.api.Assertions.*;

                class CalcTest {
                    @Test @DisplayName("Soma positivos") void soma() { assertEquals(3, new Calc().soma(1, 2)); }
                    @Test void errada() { assertEquals(4, new Calc().soma(1, 2), "conta errada"); }
                    @Disabled("depois") @Test void pulada() { }
                    @ParameterizedTest @ValueSource(ints = {1, 2}) void par(int x) { assertTrue(x > 0); }
                    @Nested class Interno { @Test void dentro() { } }
                }
                """;

        @Test
        void listaCadaCasoComStatusEMensagem() {
            assumeTrue(executor.disponivel(), "JDK indisponível");
            ResultadoExecucao r = executor.executar(dir, projeto(alvo), alvo, teste);

            assertThat(r.situacao()).as(r.saida()).isEqualTo(Situacao.REPROVADO);
            assertThat(r.casos()).extracting(CasoTeste::id, CasoTeste::nome, CasoTeste::status).contains(
                    tuple("app.CalcTest#soma()", "Soma positivos", CasoTeste.Status.PASSOU),
                    tuple("app.CalcTest#errada()", "errada()", CasoTeste.Status.FALHOU),
                    tuple("app.CalcTest#pulada()", "pulada()", CasoTeste.Status.IGNORADO),
                    tuple("app.CalcTest#par(int)", "par(int) [1] 1", CasoTeste.Status.PASSOU),
                    tuple("app.CalcTest$Interno#dentro()", "dentro()", CasoTeste.Status.PASSOU));
            CasoTeste errada = r.casos().stream().filter(c -> c.nome().equals("errada()")).findFirst().orElseThrow();
            assertThat(errada.mensagem()).contains("conta errada");
            assertThat(errada.grupo()).isEqualTo("CalcTest");
            assertThat(CasoTeste.ids(r.casos())).hasSize(5);
        }

        @Test
        void executaSomenteOsSelecionados() {
            assumeTrue(executor.disponivel(), "JDK indisponível");
            ResultadoExecucao r = executor.executar(dir, projeto(alvo), alvo, teste,
                    List.of("app.CalcTest#soma()", "app.CalcTest#par(int)", "app.CalcTest$Interno#dentro()"));

            assertThat(r.situacao()).as(r.saida()).isEqualTo(Situacao.APROVADO);
            assertThat(r.testesExecutados()).isEqualTo(4);
            assertThat(r.casos()).extracting(CasoTeste::id).doesNotContain("app.CalcTest#errada()");
        }
    }

    @Nested
    class Python {
        final ExecutorPython executor = new ExecutorPython(Configuracoes.padrao(), new ObjectMapper());
        final ArquivoFonte alvo = new ArquivoFonte("pkg/calc.py", Linguagem.PYTHON, "def soma(a, b):\n    return a + b\n");
        final String teste = """
                import pytest
                from calc import soma

                def test_soma():
                    assert soma(1, 2) == 3

                def test_errada():
                    assert soma(1, 2) == 4, "conta errada"

                @pytest.mark.parametrize("x", [1, "a b"])
                def test_par(x):
                    assert x

                class TestGrupo:
                    def test_dentro(self):
                        assert soma(0, 0) == 0
                """;

        @Test
        void listaCasosESeleciona() {
            assumeTrue(executor.disponivel(), "pytest não instalado");
            ResultadoExecucao todos = executor.executar(dir.resolve("a"), projeto(alvo), alvo, teste);

            assertThat(todos.situacao()).as(todos.saida()).isEqualTo(Situacao.REPROVADO);
            assertThat(todos.casos()).extracting(CasoTeste::id, CasoTeste::grupo, CasoTeste::status).containsExactly(
                    tuple("pkg/test_calc.py::test_soma", "", CasoTeste.Status.PASSOU),
                    tuple("pkg/test_calc.py::test_errada", "", CasoTeste.Status.FALHOU),
                    tuple("pkg/test_calc.py::test_par[1]", "", CasoTeste.Status.PASSOU),
                    tuple("pkg/test_calc.py::test_par[a b]", "", CasoTeste.Status.PASSOU),
                    tuple("pkg/test_calc.py::TestGrupo::test_dentro", "TestGrupo", CasoTeste.Status.PASSOU));
            assertThat(todos.casos().get(1).mensagem()).contains("conta errada");

            ResultadoExecucao alguns = executor.executar(dir.resolve("b"), projeto(alvo), alvo, teste,
                    List.of("pkg/test_calc.py::test_par[a b]", "pkg/test_calc.py::TestGrupo::test_dentro"));
            assertThat(alguns.situacao()).as(alguns.saida()).isEqualTo(Situacao.APROVADO);
            assertThat(alguns.casos()).hasSize(2);
        }
    }

    @Nested
    class JavaScript {
        final ExecutorJavaScript executor = new ExecutorJavaScript(Configuracoes.padrao(), new ObjectMapper());
        final ArquivoFonte alvo = new ArquivoFonte("calc.js", Linguagem.JAVASCRIPT,
                "function soma(a, b) { return a + b; }\nmodule.exports = { soma };\n");
        final String teste = """
                const { test, describe, it } = require('node:test');
                const assert = require('node:assert/strict');
                const { soma } = require('./calc.js');

                test('soma (positivos)', () => assert.equal(soma(1, 2), 3));
                test('errada', () => assert.equal(soma(1, 2), 4, 'conta errada'));
                test.skip('pulada', () => {});
                describe('Grupo', () => {
                  it('dentro', () => assert.equal(soma(0, 0), 0));
                });
                test('com subtestes', async (t) => {
                  await t.test('sub', () => {});
                });
                """;

        @Test
        void listaCasosESeleciona() {
            assumeTrue(executor.disponivel(), "Node.js não instalado");
            ResultadoExecucao todos = executor.executar(dir.resolve("a"), projeto(alvo), alvo, teste);

            assertThat(todos.situacao()).as(todos.saida()).isEqualTo(Situacao.REPROVADO);
            assertThat(todos.casos()).extracting(CasoTeste::id, CasoTeste::nome, CasoTeste::status).containsExactly(
                    tuple("soma (positivos)", "soma (positivos)", CasoTeste.Status.PASSOU),
                    tuple("errada", "errada", CasoTeste.Status.FALHOU),
                    tuple("pulada", "pulada", CasoTeste.Status.IGNORADO),
                    tuple("Grupo dentro", "dentro", CasoTeste.Status.PASSOU),
                    tuple("com subtestes", "sub", CasoTeste.Status.PASSOU));
            assertThat(todos.casos().get(1).mensagem()).contains("conta errada");

            ResultadoExecucao alguns = executor.executar(dir.resolve("b"), projeto(alvo), alvo, teste,
                    List.of("soma (positivos)", "Grupo dentro", "com subtestes"));
            assertThat(alguns.situacao()).as(alguns.saida()).isEqualTo(Situacao.APROVADO);
            assertThat(alguns.casos()).extracting(CasoTeste::status).containsOnly(CasoTeste.Status.PASSOU);
            assertThat(alguns.casos()).extracting(CasoTeste::id).doesNotContain("errada");
        }

        @Test
        void padraoEscapaCaracteresDeRegex() {
            String padrao = ExecutorJavaScript.padraoNomes(List.of("soma (a+b)", "x.y"));
            assertThat(padrao).isEqualTo("^(?:soma \\(a\\+b\\)|x\\.y)$");
            assertThat(Pattern.compile(padrao).matcher("soma (a+b)").matches()).isTrue();
            assertThat(Pattern.compile(padrao).matcher("xzy").matches()).isFalse();
        }
    }

    @Nested
    class Go {
        final ExecutorGo executor = new ExecutorGo(Configuracoes.padrao());
        final ArquivoFonte alvo = new ArquivoFonte("calc.go", Linguagem.GO,
                "package calc\n\nfunc Soma(a, b int) int {\n\treturn a + b\n}\n");
        final String teste = """
                package calc

                import "testing"

                func TestSoma(t *testing.T) {
                	if Soma(1, 2) != 3 {
                		t.Fatal("esperava 3")
                	}
                }

                func TestErrada(t *testing.T) {
                	t.Errorf("conta errada: %d", Soma(1, 2))
                }

                func TestTabela(t *testing.T) {
                	t.Run("zero", func(t *testing.T) {})
                	t.Run("um", func(t *testing.T) {})
                }
                """;

        @Test
        void listaCasosESeleciona() {
            assumeTrue(executor.disponivel(), "Go não instalado");
            ResultadoExecucao todos = executor.executar(dir.resolve("a"), projeto(alvo), alvo, teste);

            assertThat(todos.situacao()).as(todos.saida()).isEqualTo(Situacao.REPROVADO);
            assertThat(todos.casos()).extracting(CasoTeste::id, CasoTeste::nome, CasoTeste::grupo, CasoTeste::status)
                    .containsExactly(
                            tuple("TestSoma", "TestSoma", "", CasoTeste.Status.PASSOU),
                            tuple("TestErrada", "TestErrada", "", CasoTeste.Status.FALHOU),
                            tuple("TestTabela", "zero", "TestTabela", CasoTeste.Status.PASSOU),
                            tuple("TestTabela", "um", "TestTabela", CasoTeste.Status.PASSOU));
            assertThat(todos.casos().get(1).mensagem()).contains("conta errada: 3");

            ResultadoExecucao alguns = executor.executar(dir.resolve("b"), projeto(alvo), alvo, teste,
                    List.of("TestSoma", "TestTabela"));
            assertThat(alguns.situacao()).as(alguns.saida()).isEqualTo(Situacao.APROVADO);
            assertThat(CasoTeste.ids(alguns.casos())).containsExactly("TestSoma", "TestTabela");
        }

        @Test
        void leSaidaComSubtestesEMensagens() {
            String saida = """
                    === RUN   TestA
                    --- PASS: TestA (0.01s)
                    === RUN   TestB
                    === RUN   TestB/caso_1
                        x_test.go:9: ruim
                    --- FAIL: TestB (0.00s)
                        --- FAIL: TestB/caso_1 (0.00s)
                    === RUN   TestC
                        x_test.go:12: depois
                    --- SKIP: TestC (0.00s)
                    FAIL
                    """;
            assertThat(ExecutorGo.casos(saida)).extracting(CasoTeste::id, CasoTeste::nome, CasoTeste::status, CasoTeste::mensagem)
                    .containsExactly(
                            tuple("TestA", "TestA", CasoTeste.Status.PASSOU, null),
                            tuple("TestB", "caso 1", CasoTeste.Status.FALHOU, "x_test.go:9: ruim"),
                            tuple("TestC", "TestC", CasoTeste.Status.IGNORADO, "x_test.go:12: depois"));
            assertThat(ExecutorGo.padraoNomes(List.of("TestA", "TestB"))).isEqualTo("^(TestA|TestB)$");
        }
    }

    @Test
    void mensagensLongasSaoLimitadas() {
        CasoTeste c = new CasoTeste("a", "a", null, CasoTeste.Status.FALHOU, null, "x".repeat(10_000));
        assertThat(c.mensagem()).hasSizeLessThan(CasoTeste.MAX_MENSAGEM + 10).endsWith("[…]");
        assertThat(c.grupo()).isEmpty();
        assertThat(new CasoTeste("a", "a", "", CasoTeste.Status.PASSOU, null, "  ").mensagem()).isNull();
    }
}
