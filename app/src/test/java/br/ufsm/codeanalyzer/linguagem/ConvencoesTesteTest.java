package br.ufsm.codeanalyzer.linguagem;

import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ConvencoesTesteTest {

    @Test
    void nomesDosArquivosDeTestePorLinguagem() {
        assertThat(nome("src/Conta.java", Linguagem.JAVA, "public class ContaTest {}")).isEqualTo("ContaTest.java");
        assertThat(nome("src/Conta.java", Linguagem.JAVA, "class ContaUnitTest {}")).isEqualTo("ContaUnitTest.java");
        assertThat(nome("src/Conta.java", Linguagem.JAVA, "// sem classe")).isEqualTo("ContaTest.java");
        assertThat(nome("pkg/conta.py", Linguagem.PYTHON, "")).isEqualTo("test_conta.py");
        assertThat(nome("lib/soma.mjs", Linguagem.JAVASCRIPT, "")).isEqualTo("soma.test.mjs");
        assertThat(nome("calc/calc.go", Linguagem.GO, "")).isEqualTo("calc_test.go");
        assertThat(nome("Conta.cs", Linguagem.CSHARP, "")).isEqualTo("ContaTests.cs");
    }

    @Test
    void instrucoesIncluemPacoteEBibliotecas() {
        ArquivoFonte java = new ArquivoFonte("Conta.java", Linguagem.JAVA, "package br.app;\npublic class Conta {}");
        assertThat(ConvencoesTeste.instrucoes(java)).contains("ContaTest").contains("br.app").contains("Mockito");

        ArquivoFonte semPacote = new ArquivoFonte("Conta.java", Linguagem.JAVA, "public class Conta {}");
        assertThat(ConvencoesTeste.instrucoes(semPacote)).contains("pacote padrão");

        ArquivoFonte go = new ArquivoFonte("calc.go", Linguagem.GO, "package calc\n");
        assertThat(ConvencoesTeste.instrucoes(go)).contains("(calc)");
    }

    @Test
    void detectaLinguagem() {
        assertThat(Linguagem.porNomeArquivo("A.JAVA")).hasValue(Linguagem.JAVA);
        assertThat(Linguagem.porNomeArquivo("x.tsx")).hasValue(Linguagem.TYPESCRIPT);
        assertThat(Linguagem.porNomeArquivo("Makefile")).isEmpty();
        assertThat(Linguagem.porNomeArquivo("arquivo.")).isEmpty();
        assertThat(Linguagem.porId("C#")).hasValue(Linguagem.CSHARP);
        assertThat(Linguagem.porId("python")).hasValue(Linguagem.PYTHON);
        assertThat(Linguagem.porId("")).isEmpty();
    }

    private static String nome(String caminho, Linguagem l, String teste) {
        return ConvencoesTeste.nomeArquivoTeste(new ArquivoFonte(caminho, l, ""), teste);
    }
}
