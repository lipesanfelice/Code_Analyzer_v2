package br.ufsm.codeanalyzer.metricas;

import br.ufsm.codeanalyzer.linguagem.Linguagem;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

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
        assertThat(porNome(rust).get("proximo").complexidade()).isEqualTo(2);   // o braço _ => não conta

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
    void typescriptComGenericosEDesestruturacao() {
        MetricasCodigo m = CalculadoraMetricas.calcular("""
                export interface Movimento {
                  valor: number;
                  tipo: 'credito' | 'debito';
                }

                export class Conta {
                  private saldo: number;

                  constructor(inicial: number) {
                    if (inicial < 0) throw new Error('negativo');
                    this.saldo = inicial;
                  }

                  public sacar(v: number): void {
                    if (v <= 0 || v > this.saldo) {
                      throw new Error('inválido');
                    }
                    this.saldo -= v;
                  }

                  aplicar(movs: Movimento[]): number {
                    for (const m of movs) {
                      this.saldo += m.tipo === 'credito' ? m.valor : -m.valor;
                    }
                    return this.saldo;
                  }
                }

                export function classificar<T extends { saldo: number }>(c: T): string {
                  return c.saldo > 1000 ? 'alto' : 'baixo';
                }

                export const media = (xs: number[]): number => {
                  return xs.length ? xs.reduce((a, b) => a + b, 0) / xs.length : 0;
                };

                export function Cartao({ titulo, filhos }: { titulo: string; filhos: string[] }): string {
                  if (!filhos.length) return titulo;
                  return `${titulo}: ${filhos.join(', ')}`;
                }
""", Linguagem.TYPESCRIPT);

        assertThat(m.funcoes()).extracting(MetricasCodigo.Funcao::nome)
                .containsExactly("constructor", "sacar", "aplicar", "classificar", "media", "Cartao");
        Map<String, MetricasCodigo.Funcao> f = porNome(m);
        assertThat(f.get("classificar").complexidade()).isEqualTo(2);
        assertThat(f.get("Cartao").parametros()).isEqualTo(1);   // um objeto desestruturado
        assertThat(f.get("Cartao").complexidade()).isEqualTo(2);
    }

    @Test
    void kotlinContaCadaRamoDoWhen() {
        MetricasCodigo m = CalculadoraMetricas.calcular("""
                fun classificar(saldo: Double): String = when {
                    saldo > 1000 -> "alto"
                    saldo > 100 -> "médio"
                    else -> "baixo"
                }

                fun dobrar(xs: List<Int>, f: (Int) -> Int): List<Int> {
                    return xs.map { x -> f(x) * 2 }
                }
""", Linguagem.KOTLIN);

        Map<String, MetricasCodigo.Funcao> f = porNome(m);
        assertThat(f.get("classificar").complexidade()).isEqualTo(3);   // dois ramos além do else
        assertThat(f.get("dobrar").complexidade()).isEqualTo(1);        // (Int) -> Int e lambda não são decisões
        assertThat(f.get("dobrar").parametros()).isEqualTo(2);
    }

    @Test
    void csharpPhpECpp() {
        assertThat(porNome(CalculadoraMetricas.calcular("""
                using System;
                using System.Collections.Generic;
                using System.Linq;

                namespace Banco
                {
                    public class Conta
                    {
                        public decimal Saldo { get; private set; }

                        public Conta(decimal inicial)
                        {
                            if (inicial < 0) throw new ArgumentException("negativo");
                            Saldo = inicial;
                        }

                        public void Sacar(decimal v)
                        {
                            if (v <= 0 || v > Saldo)
                            {
                                throw new InvalidOperationException("inválido");
                            }
                            Saldo -= v;
                        }

                        public static decimal Total(IEnumerable<Conta> contas)
                        {
                            return contas.Where(c => c.Saldo > 0).Sum(c => c.Saldo);
                        }

                        public string Classificar() => Saldo > 1000 ? "alto" : "baixo";
                    }
                }
""", Linguagem.CSHARP))).containsOnlyKeys("Conta", "Sacar", "Total")
                .hasEntrySatisfying("Sacar", f -> assertThat(f.complexidade()).isEqualTo(3));

        assertThat(porNome(CalculadoraMetricas.calcular("""
                <?php

                namespace Banco;

                class Conta
                {
                    private float $saldo;

                    public function __construct(float $inicial)
                    {
                        if ($inicial < 0) {
                            throw new \\InvalidArgumentException("negativo");
                        }
                        $this->saldo = $inicial;
                    }

                    public function sacar(float $v): void
                    {
                        if ($v <= 0 || $v > $this->saldo) {
                            throw new \\RuntimeException("inválido: {$v}");
                        }
                        $this->saldo -= $v;
                    }

                    public static function total(array $contas): float
                    {
                        return array_sum(array_map(fn($c) => $c->saldo ?? 0, $contas));
                    }
                }

                function classificar(float $saldo): string
                {
                    foreach ([1000 => 'alto', 100 => 'médio'] as $limite => $nome) {
                        if ($saldo > $limite) return $nome;
                    }
                    return 'baixo';
                }
""", Linguagem.PHP))).containsOnlyKeys("__construct", "sacar", "total", "classificar")
                .hasEntrySatisfying("classificar", f -> assertThat(f.complexidade()).isEqualTo(3));

        assertThat(porNome(CalculadoraMetricas.calcular("""
                #include <stdexcept>
                #include <string>
                #include <vector>

                namespace banco {

                class Conta {
                public:
                    explicit Conta(double inicial) : saldo_(inicial) {
                        if (inicial < 0) throw std::invalid_argument("negativo");
                    }

                    void sacar(double v) {
                        if (v <= 0 || v > saldo_) {
                            throw std::runtime_error("inválido");
                        }
                        saldo_ -= v;
                    }

                    double saldo() const { return saldo_; }

                private:
                    double saldo_;
                };

                std::string classificar(const Conta &c) {
                    return c.saldo() > 1000 ? "alto" : "baixo";
                }

                template <typename T>
                T soma(const std::vector<T> &xs) {
                    T total{};
                    for (const auto &x : xs) total += x;
                    return total;
                }

                }  // namespace banco
""", Linguagem.CPP))).containsOnlyKeys("Conta", "sacar", "saldo", "classificar", "soma")
                .hasEntrySatisfying("sacar", f -> assertThat(f.complexidade()).isEqualTo(3));
    }

    /** Código incompleto, quebrado ou de outra linguagem nunca pode derrubar o cálculo. */
    @Test
    void nuncaFalhaComCodigoIncompletoOuDeOutraLinguagem() {
        List<String> amostras = List.of(
                "class A { void f(int x) { if (x > 0) { g(`${x ? `<b>` : ''}`); } } }",
                "def f(x):\n    \"\"\"doc\n    return [y for y in x if y]\n",
                "fn f<'a>(x: &'a str) -> &'a str { match x { _ => x } }",
                "function f<T extends { id: number }>({ a, b }: { a: T; b: T }) { return /[}{]/.test(a) }",
                "fun f() = \"${if (x) \"a\" else \"b\"}\"\nclass B { init { when { x -> 1 } } }",
                "def g\n  \"#{a ? \"b\" : 'c'}\"\nend",
                "int main() { /* nunca fecha", "}}}{{{)))(((>>><<<'\"`");
        for (String amostra : amostras) {
            for (int fim = 0; fim <= amostra.length(); fim++) {
                String trecho = amostra.substring(0, fim);
                for (Linguagem l : Linguagem.values()) {
                    assertThatCode(() -> {
                        CalculadoraMetricas.calcular(trecho, l);
                        CalculadoraMetricas.calcularTestes(trecho, l);
                    }).as("%s: %s", l, trecho).doesNotThrowAnyException();
                }
            }
        }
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
