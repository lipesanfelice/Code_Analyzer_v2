package br.ufsm.codeanalyzer.ia;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ExtratorCodigoTest {

    @Test
    void extraiOMaiorBlocoIgnorandoTextoAoRedor() {
        String resposta = "Aqui está:\n```bash\nls\n```\n\n```java\nclass ATest {\n  void t() {}\n}\n```\nBoa sorte!";
        assertThat(ExtratorCodigo.extrair(resposta)).isEqualTo("class ATest {\n  void t() {}\n}\n");
    }

    @Test
    void blocoSemFechamentoESemBlocos() {
        assertThat(ExtratorCodigo.extrair("```python\ndef test_x():\n    pass")).isEqualTo("def test_x():\n    pass\n");
        assertThat(ExtratorCodigo.extrair("  def test_x(): pass  ")).isEqualTo("def test_x(): pass\n");
        assertThat(ExtratorCodigo.extrair(null)).isEmpty();
    }

    @Test
    void aceitaQuebrasDeLinhaWindows() {
        assertThat(ExtratorCodigo.extrair("```java\r\nclass A {}\r\n```")).isEqualTo("class A {}\n");
    }
}
