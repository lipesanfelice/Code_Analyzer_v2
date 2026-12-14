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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Executores que dependem de ferramentas externas: são ignorados se a ferramenta não estiver instalada. */
class ExecutoresScriptTest {

    @TempDir
    Path dir;

    private static EntradaProjeto projeto(ArquivoFonte alvo) {
        return new EntradaProjeto(List.of(alvo), List.of(alvo), List.of());
    }

    @Nested
    class Python {
        final ExecutorPython executor = new ExecutorPython(Configuracoes.padrao(), new ObjectMapper());
        final ArquivoFonte alvo = new ArquivoFonte("pkg/conta.py", Linguagem.PYTHON, """
                def sacar(saldo, valor):
                    if valor > saldo:
                        raise ValueError("saldo insuficiente")
                    return saldo - valor


                def nunca():
                    return 1
                """);

        @Test
        void aprovaEMedeCobertura() {
            assumeTrue(executor.disponivel(), "pytest não instalado");
            ResultadoExecucao r = executor.executar(dir, projeto(alvo), alvo, """
                    import pytest
                    from conta import sacar

                    def test_saque():
                        assert sacar(10, 3) == 7

                    def test_saldo_insuficiente():
                        with pytest.raises(ValueError):
                            sacar(1, 5)
                    """);

            assertThat(r.situacao()).as(r.saida()).isEqualTo(Situacao.APROVADO);
            assertThat(r.testesExecutados()).isEqualTo(2);
            if (executor.ferramenta().contains("coverage")) {
                assertThat(r.cobertura()).isNotNull();
                assertThat(r.cobertura().linhasNaoCobertas()).contains(8);
                assertThat(r.cobertura().linhasCobertas()).contains(2, 4);
            }
        }

        @Test
        void reprovaEDistingueErroDeColeta() {
            assumeTrue(executor.disponivel(), "pytest não instalado");
            ResultadoExecucao falha = executor.executar(dir.resolve("a"), projeto(alvo), alvo,
                    "from conta import sacar\n\ndef test_x():\n    assert sacar(10, 3) == 8\n");
            ResultadoExecucao coleta = executor.executar(dir.resolve("b"), projeto(alvo), alvo,
                    "from conta import inexistente\n\ndef test_x():\n    pass\n");
            ResultadoExecucao sintaxe = executor.executar(dir.resolve("c"),
                    projeto(new ArquivoFonte("x.py", Linguagem.PYTHON, "def f(:\n")),
                    new ArquivoFonte("x.py", Linguagem.PYTHON, "def f(:\n"), "def test_x(): pass\n");

            assertThat(falha.situacao()).isEqualTo(Situacao.REPROVADO);
            assertThat(falha.testesFalharam()).isEqualTo(1);
            assertThat(coleta.situacao()).isEqualTo(Situacao.ERRO_COMPILACAO);
            assertThat(sintaxe.situacao()).isEqualTo(Situacao.FONTE_NAO_COMPILA);
        }
    }

    @Nested
    class JavaScript {
        final ExecutorJavaScript executor = new ExecutorJavaScript(Configuracoes.padrao(), new ObjectMapper());

        @Test
        void commonJs() {
            assumeTrue(executor.disponivel(), "Node.js não instalado");
            ArquivoFonte alvo = new ArquivoFonte("src/soma.js", Linguagem.JAVASCRIPT, """
                    function soma(a, b) {
                      if (typeof a !== 'number') {
                        throw new TypeError('a');
                      }
                      return a + b;
                    }
                    module.exports = { soma };
                    """);
            ResultadoExecucao r = executor.executar(dir, projeto(alvo), alvo, """
                    const test = require('node:test');
                    const assert = require('node:assert/strict');
                    const { soma } = require('./soma.js');

                    test('soma dois números', () => {
                      assert.equal(soma(2, 3), 5);
                    });
                    """);

            assertThat(r.situacao()).as(r.saida()).isEqualTo(Situacao.APROVADO);
            assertThat(r.testesExecutados()).isEqualTo(1);
            if (executor.ferramenta().contains("LCOV")) {
                assertThat(r.cobertura()).isNotNull();
                assertThat(r.cobertura().linhasNaoCobertas()).contains(3);
                assertThat(r.cobertura().linhasCobertas()).contains(5);
            }
        }

        @Test
        void modulosEsEFalhas() {
            assumeTrue(executor.disponivel(), "Node.js não instalado");
            ArquivoFonte alvo = new ArquivoFonte("dobro.js", Linguagem.JAVASCRIPT,
                    "export function dobro(x) {\n  return x * 2;\n}\n");
            ResultadoExecucao r = executor.executar(dir, projeto(alvo), alvo, """
                    import { test } from 'node:test';
                    import assert from 'node:assert/strict';
                    import { dobro } from './dobro.js';

                    test('ok', () => assert.equal(dobro(2), 4));
                    test('falha', () => assert.equal(dobro(2), 5));
                    """);

            assertThat(r.situacao()).as(r.saida()).isEqualTo(Situacao.REPROVADO);
            assertThat(r.testesExecutados()).isEqualTo(2);
            assertThat(r.testesFalharam()).isEqualTo(1);
        }

        @Test
        void naoAceitaJsx() {
            assertThat(executor.aceita(new ArquivoFonte("App.jsx", Linguagem.JAVASCRIPT, ""))).isFalse();
            assertThat(executor.aceita(new ArquivoFonte("a.mjs", Linguagem.JAVASCRIPT, ""))).isTrue();
        }
    }

    @Nested
    class Go {
        final ExecutorGo executor = new ExecutorGo(Configuracoes.padrao());
        final ArquivoFonte alvo = new ArquivoFonte("calc/calc.go", Linguagem.GO, """
                package calc

                func Max(a, b int) int {
                	if a > b {
                		return a
                	}
                	return b
                }

                func Nunca() int {
                	return 0
                }
                """);

        @Test
        void aprovaEMedeCobertura() {
            assumeTrue(executor.disponivel(), "Go não instalado");
            ResultadoExecucao r = executor.executar(dir, projeto(alvo), alvo, """
                    package calc

                    import "testing"

                    func TestMax(t *testing.T) {
                    	if Max(3, 1) != 3 {
                    		t.Fatal("esperava 3")
                    	}
                    }
                    """);

            assertThat(r.situacao()).as(r.saida()).isEqualTo(Situacao.APROVADO);
            assertThat(r.testesExecutados()).isEqualTo(1);
            assertThat(r.cobertura()).isNotNull();
            assertThat(r.cobertura().linhasNaoCobertas()).contains(7, 11);
            assertThat(r.cobertura().linhasCobertas()).contains(5);
            assertThat(r.cobertura().metodos()).extracting(Cobertura.MetodoCobertura::nome).containsExactly("Max", "Nunca");
        }

        @Test
        void erroDeCompilacaoDoTeste() {
            assumeTrue(executor.disponivel(), "Go não instalado");
            ResultadoExecucao r = executor.executar(dir, projeto(alvo), alvo,
                    "package calc\n\nimport \"testing\"\n\nfunc TestX(t *testing.T) { Min(1, 2) }\n");

            assertThat(r.situacao()).as(r.saida()).isEqualTo(Situacao.ERRO_COMPILACAO);
        }
    }
}
