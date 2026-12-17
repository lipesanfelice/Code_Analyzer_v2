package br.ufsm.codeanalyzer.metricas;

import br.ufsm.codeanalyzer.linguagem.Linguagem;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class CalculadoraMetricasTest {

    private static Map<String, MetricasCodigo.Funcao> porNome(MetricasCodigo m) {
        return m.funcoes().stream().collect(Collectors.toMap(MetricasCodigo.Funcao::nome, Function.identity()));
    }

    @Test
    void javaContaLinhasFuncoesEComplexidade() {
        String codigo = """
                package banco;

                /** Conta bancária. */
                public class Conta {
                    private double saldo; // em reais

                    @Override
                    public String toString() {
                        return "Conta { saldo = " + saldo + " }";   // chaves na string não contam
                    }

                    public void sacar(double valor,
                                      boolean especial) throws SaldoException {
                        if (valor <= 0 || valor > 1000) {
                            throw new IllegalArgumentException("valor inválido");
                        }
                        for (int i = 0; i < 3; i++) {
                            if (especial && i > 1) {
                                saldo -= valor;
                            }
                        }
                        /* if (falso) { while (true) {} } */
                        saldo = valor > saldo ? 0 : saldo - valor;
                    }

                    public Conta() {
                        Runnable r = () -> {
                            if (saldo > 0) { saldo = 0; }
                        };
                    }
                }
                """;
        MetricasCodigo m = CalculadoraMetricas.calcular(codigo, Linguagem.JAVA);

        assertThat(m.linhasTotais()).isEqualTo(31);
        assertThat(m.linhasComentario()).isEqualTo(2);
        assertThat(m.linhasEmBranco()).isEqualTo(4);
        assertThat(m.linhasCodigo()).isEqualTo(25);
        assertThat(m.funcoes()).extracting(MetricasCodigo.Funcao::nome).containsExactly("toString", "sacar", "Conta");

        Map<String, MetricasCodigo.Funcao> f = porNome(m);
        assertThat(f.get("toString").complexidade()).isEqualTo(1);
        assertThat(f.get("toString").linhaInicio()).isEqualTo(8);
        assertThat(f.get("sacar").parametros()).isEqualTo(2);
        // if, ||, for, if, &&, ternário = 6 decisões
        assertThat(f.get("sacar").complexidade()).isEqualTo(7);
        assertThat(f.get("sacar").aninhamento()).isEqualTo(2);
        assertThat(f.get("sacar").linhaInicio()).isEqualTo(12);
        assertThat(f.get("sacar").linhaFim()).isEqualTo(24);
        // a lambda faz parte do construtor
        assertThat(f.get("Conta").complexidade()).isEqualTo(2);
        assertThat(m.complexidadeMaxima()).isEqualTo(7);
        assertThat(m.complexidadeTotal()).isEqualTo(10);
        assertThat(m.halstead().volume()).isPositive();
        assertThat(m.indiceManutenibilidade()).isBetween(0.0, 100.0);
    }

    @Test
    void pythonUsaIndentacaoEDocstrings() {
        String codigo = """
                import math


                def area(raio):
                    \"\"\"Área do círculo.

                    Levanta erro para raio negativo.
                    \"\"\"
                    if raio < 0 or raio is None:
                        raise ValueError("raio # negativo")
                    return math.pi * raio ** 2


                class Forma:
                    def escala(self, fator, *, limite=10):
                        resultado = []
                        for x in range(fator):
                            if x > limite:
                                break
                            elif x == 3 and fator > 2:
                                continue
                            resultado.append([y for y in range(x) if y % 2])
                        return resultado
                """;
        MetricasCodigo m = CalculadoraMetricas.calcular(codigo, Linguagem.PYTHON);

        assertThat(m.linhasComentario()).isEqualTo(3);   // a linha vazia dentro da docstring conta como em branco
        assertThat(m.funcoes()).extracting(MetricasCodigo.Funcao::nome).containsExactly("area", "escala");
        Map<String, MetricasCodigo.Funcao> f = porNome(m);
        assertThat(f.get("area").complexidade()).isEqualTo(3);            // if, or
        assertThat(f.get("area").linhaFim()).isEqualTo(11);
        assertThat(f.get("escala").parametros()).isEqualTo(3);            // self não conta; * conta como marcador
        // for, if, elif, and, for (compreensão), if (compreensão)
        assertThat(f.get("escala").complexidade()).isEqualTo(7);
        assertThat(f.get("escala").aninhamento()).isEqualTo(2);         // for > if
    }

    @Test
    void javascriptReconheceSetasEIgnoraCallbacks() {
        String codigo = """
                const soma = (a, b) => {
                  return a + b;
                };

                function dividir(a, b) {
                  if (b === 0) throw new Error('divisão por zero');
                  return a / b;
                }

                class Calculadora {
                  media(lista) {
                    return lista.length ? lista.reduce((x, y) => { return x + y; }, 0) / lista.length : 0;
                  }
                }

                describe('calculadora', () => {
                  it('soma', () => { soma(1, 2); });
                });

                module.exports = { soma, dividir, multiplicar: function (a, b) { return a * b ?? 0; } };
                """;
        MetricasCodigo m = CalculadoraMetricas.calcular(codigo, Linguagem.JAVASCRIPT);

        assertThat(m.funcoes()).extracting(MetricasCodigo.Funcao::nome)
                .containsExactly("soma", "dividir", "media", "multiplicar");
        Map<String, MetricasCodigo.Funcao> f = porNome(m);
        assertThat(f.get("soma").parametros()).isEqualTo(2);
        assertThat(f.get("dividir").complexidade()).isEqualTo(2);
        assertThat(f.get("media").complexidade()).isEqualTo(2);           // ternário
        assertThat(f.get("multiplicar").complexidade()).isEqualTo(2);     // ??
    }

    @Test
    void goRustCERuby() {
        MetricasCodigo go = CalculadoraMetricas.calcular("""
                package conta

                import (
                    "errors"
                )

                func (c *Conta) Sacar(valor float64) (float64, error) {
                    if valor <= 0 || valor > c.Saldo {
                        return 0, errors.New("valor inválido")
                    }
                    c.Saldo -= valor
                    return c.Saldo, nil
                }

                func Nova() *Conta {
                    return &Conta{Saldo: 0}
                }
                """, Linguagem.GO);
        assertThat(go.funcoes()).extracting(MetricasCodigo.Funcao::nome).containsExactly("Sacar", "Nova");
        assertThat(porNome(go).get("Sacar").complexidade()).isEqualTo(3);
        assertThat(porNome(go).get("Sacar").parametros()).isEqualTo(1);

        MetricasCodigo rust = CalculadoraMetricas.calcular("""
                impl<'a> Leitor<'a> {
                    pub fn proximo(&mut self, c: char) -> Option<&'a str> {
                        match c {
                            'a' => Some("a"),
                            _ => None,
                        }
                    }
                }
                """, Linguagem.RUST);
        assertThat(rust.funcoes()).extracting(MetricasCodigo.Funcao::nome).containsExactly("proximo");
        assertThat(porNome(rust).get("proximo").parametros()).isEqualTo(1);
        assertThat(porNome(rust).get("proximo").complexidade()).isEqualTo(3);

        MetricasCodigo c = CalculadoraMetricas.calcular("""
                #include <stdio.h>

                static int maximo(int a, int b)
                {
                    return a > b ? a : b;
                }

                int Pilha::topo(void) const {
                    while (vazia()) { esperar(); }
                    return dados[0];
                }
                """, Linguagem.CPP);
        assertThat(c.funcoes()).extracting(MetricasCodigo.Funcao::nome).containsExactly("maximo", "Pilha::topo");
        assertThat(porNome(c).get("maximo").complexidade()).isEqualTo(2);
        assertThat(porNome(c).get("Pilha::topo").parametros()).isZero();

        MetricasCodigo ruby = CalculadoraMetricas.calcular("""
                class Conta
                  def sacar(valor)
                    raise ArgumentError, "inválido" if valor <= 0
                    @saldo -= valor unless bloqueada?
                  end

                  def self.nova
                    new
                  end
                end
                """, Linguagem.RUBY);
        assertThat(ruby.funcoes()).extracting(MetricasCodigo.Funcao::nome).containsExactly("sacar", "nova");
        assertThat(porNome(ruby).get("sacar").complexidade()).isEqualTo(3);
        assertThat(porNome(ruby).get("sacar").linhaFim()).isEqualTo(5);
    }

    @Test
    void javascriptComTemplatesAninhadosERegex() {
        String codigo = """
                const esc = (s) => {
                  return String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;' }[c] || c));
                };

                function cartao(arq) {
                  return `<div>${arq.erro ? `<b class="${arq.ok ? 'x' : "y"}">{</b>` : ''}</div>`;
                }

                function divide(a, b) {
                  if (b) return a / b / 2;
                  return 0;
                }
                """;
        MetricasCodigo m = CalculadoraMetricas.calcular(codigo, Linguagem.JAVASCRIPT);

        assertThat(m.funcoes()).extracting(MetricasCodigo.Funcao::nome).containsExactly("esc", "cartao", "divide");
        Map<String, MetricasCodigo.Funcao> f = porNome(m);
        assertThat(f.get("esc").complexidade()).isEqualTo(2);         // || dentro do callback conta para esc
        assertThat(f.get("cartao").complexidade()).isEqualTo(3);      // dois ternários dentro de ${...}
        assertThat(f.get("cartao").linhaFim()).isEqualTo(7);
        assertThat(f.get("divide").complexidade()).isEqualTo(2);
        assertThat(m.indiceManutenibilidade()).isBetween(0.0, 100.0);
    }

    @Test
    void interpolacaoEmKotlinERuby() {
        MetricasCodigo kotlin = CalculadoraMetricas.calcular("""
                fun saudacao(nome: String?): String {
                    return "Olá, ${if (nome == null) "visitante" else nome}!"
                }
                """, Linguagem.KOTLIN);
        assertThat(kotlin.funcoes()).singleElement().satisfies(f -> {
            assertThat(f.nome()).isEqualTo("saudacao");
            assertThat(f.complexidade()).isEqualTo(2);
        });

        MetricasCodigo ruby = CalculadoraMetricas.calcular("""
                def saudacao(nome)
                  "Olá, #{nome.nil? ? "visitante" : nome}"
                end
                """, Linguagem.RUBY);
        assertThat(ruby.funcoes()).singleElement().satisfies(f -> assertThat(f.complexidade()).isEqualTo(2));
    }

    @Test
    void arquivoSemFuncoesEVazio() {
        MetricasCodigo vazio = CalculadoraMetricas.calcular("", Linguagem.JAVA);
        assertThat(vazio.linhasTotais()).isZero();
        assertThat(vazio.indiceManutenibilidade()).isNull();
        assertThat(vazio.funcoes()).isEmpty();

        MetricasCodigo script = CalculadoraMetricas.calcular("x = 1\nif x:\n    print(x)\n", Linguagem.PYTHON);
        assertThat(script.funcoes()).isEmpty();
        assertThat(script.complexidadeTotal()).isEqualTo(2);
        assertThat(script.complexidadeMedia()).isZero();
    }

    @Test
    void contaAssercoesDosTestes() {
        MetricasTestes java = CalculadoraMetricas.calcularTestes("""
                class SomaTest {
                    @Test void soma() {
                        assertEquals(5, new Soma().somar(2, 3));
                        assertThat(x).isTrue();
                        // assertEquals(1, 2);
                    }
                }
                """, Linguagem.JAVA);
        assertThat(java.assercoes()).isEqualTo(2);
        assertThat(java.linhasCodigo()).isEqualTo(6);

        assertThat(CalculadoraMetricas.calcularTestes("def test_a():\n    assert f(1) == 2\n    assert g()\n",
                Linguagem.PYTHON).assercoes()).isEqualTo(2);
        assertThat(CalculadoraMetricas.calcularTestes("test('x', () => { expect(f()).toBe(1); assert.equal(1, 1); });",
                Linguagem.JAVASCRIPT).assercoes()).isEqualTo(2);
        assertThat(CalculadoraMetricas.calcularTestes("if got != 2 {\n t.Errorf(\"x\")\n}", Linguagem.GO).assercoes())
                .isEqualTo(1);
    }
}
