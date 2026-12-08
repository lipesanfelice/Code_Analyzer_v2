package br.ufsm.codeanalyzer.entrada;

import br.ufsm.codeanalyzer.Configuracoes;
import br.ufsm.codeanalyzer.config.AppProperties;
import br.ufsm.codeanalyzer.linguagem.Linguagem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LeitorEntradaTest {

    final LeitorEntrada leitor = new LeitorEntrada(Configuracoes.padrao());

    @Test
    void codigoColadoUsaONomeDaClassePublica() {
        EntradaProjeto p = leitor.deCodigoColado("import x;\nclass Aux {}\npublic final class Conta {}\r\n", Linguagem.JAVA, null);

        assertThat(p.alvos()).singleElement().satisfies(a -> {
            assertThat(a.caminho()).isEqualTo("Conta.java");
            assertThat(a.conteudo()).doesNotContain("\r");
        });
    }

    @Test
    void codigoColadoRespeitaNomeSugeridoCompativel() {
        assertThat(leitor.deCodigoColado("x = 1", Linguagem.PYTHON, "util.py").alvos().get(0).caminho()).isEqualTo("util.py");
        assertThat(leitor.deCodigoColado("x = 1", Linguagem.PYTHON, "../../etc/util.java").alvos().get(0).caminho()).isEqualTo("codigo.py");
    }

    @Test
    void codigoColadoInvalido() {
        assertThatThrownBy(() -> leitor.deCodigoColado("   ", Linguagem.JAVA, null)).isInstanceOf(EntradaInvalidaException.class);
        assertThatThrownBy(() -> leitor.deCodigoColado("class A {}", null, null)).hasMessageContaining("linguagem");
        assertThatThrownBy(() -> leitor.deCodigoColado("a".repeat(200_001), Linguagem.JAVA, null)).hasMessageContaining("limite");
    }

    @Test
    void arquivoUnicoComCodificacaoWindowsEBom() {
        byte[] latin1 = "class Ação { String s = \"é\"; }".getBytes(StandardCharsets.ISO_8859_1);
        assertThat(leitor.deArquivo("Acao.java", latin1).alvos().get(0).conteudo()).contains("Ação");

        byte[] comBom = ("\uFEFF" + "print(1)").getBytes(StandardCharsets.UTF_8);
        assertThat(leitor.deArquivo("a.py", comBom).alvos().get(0).conteudo()).isEqualTo("print(1)");
    }

    @Test
    void arquivoUnicoInvalido() {
        assertThatThrownBy(() -> leitor.deArquivo("foto.png", new byte[]{1})).hasMessageContaining("não suportada");
        assertThatThrownBy(() -> leitor.deArquivo("a.java", new byte[0])).hasMessageContaining("vazio");
        assertThatThrownBy(() -> leitor.deArquivo("a.java", new byte[]{'a', 0, 'b'})).hasMessageContaining("texto");
    }

    @Test
    void zipIgnoraTestesDependenciasOcultosEArquivosNaoSuportados() throws Exception {
        Map<String, String> arquivos = new LinkedHashMap<>();
        arquivos.put("proj/src/main/java/app/Conta.java", "package app; public class Conta {}");
        arquivos.put("proj/src/test/java/app/ContaTest.java", "class ContaTest {}");
        arquivos.put("proj/node_modules/lib/index.js", "x");
        arquivos.put("proj/.git/hooks/a.py", "x");
        arquivos.put("proj/README.md", "# leia");
        arquivos.put("proj/util/vazio.py", "   ");
        arquivos.put("proj/web/app.test.js", "test()");
        EntradaProjeto p = leitor.deArquivo("proj.zip", zip(arquivos));

        assertThat(p.alvos()).extracting(ArquivoFonte::caminho).containsExactly("proj/src/main/java/app/Conta.java");
        assertThat(p.fontes()).hasSize(2);
        assertThat(p.ignorados()).containsExactlyInAnyOrder(
                "proj/src/test/java/app/ContaTest.java (arquivo de teste existente)",
                "proj/web/app.test.js (arquivo de teste existente)",
                "proj/util/vazio.py (arquivo vazio)");
    }

    @Test
    void zipSlipEhDescartado() throws Exception {
        EntradaProjeto p = leitor.deArquivo("x.zip", zip(Map.of("../../fora.java", "class Fora {}", "ok/Dentro.java", "class Dentro {}")));

        assertThat(p.alvos()).extracting(ArquivoFonte::caminho).containsExactly("ok/Dentro.java");
        assertThat(p.ignorados()).anyMatch(i -> i.contains("caminho inválido"));
    }

    @Test
    void zipBombEhBarradaPeloLimiteDescompactado() throws Exception {
        AppProperties base = Configuracoes.padrao();
        AppProperties pequeno = new AppProperties(base.ia(), base.execucao(),
                new AppProperties.Entrada(15, 200_000, 300_000), base.jobs());
        Map<String, String> arquivos = new LinkedHashMap<>();
        for (int i = 0; i < 5; i++) {
            arquivos.put("A" + i + ".java", "class A" + i + " {}\n" + "//".repeat(90_000));
        }
        assertThatThrownBy(() -> new LeitorEntrada(pequeno).deArquivo("bomba.zip", zip(arquivos)))
                .isInstanceOf(EntradaInvalidaException.class).hasMessageContaining("descompactado");
    }

    @Test
    void limiteDeArquivosAnalisadosMantemORestanteComoContexto() throws Exception {
        AppProperties base = Configuracoes.padrao();
        AppProperties doisArquivos = new AppProperties(base.ia(), base.execucao(),
                new AppProperties.Entrada(2, 200_000, 20_000_000), base.jobs());
        EntradaProjeto p = new LeitorEntrada(doisArquivos).deArquivo("p.zip",
                zip(Map.of("A.java", "class A {}", "B.java", "class B {}", "C.java", "class C {}")));

        assertThat(p.alvos()).hasSize(2);
        assertThat(p.fontes()).hasSize(3);
        assertThat(p.ignorados()).singleElement().asString().contains("C.java").contains("contexto");
    }

    @Test
    void zipCorrompidoOuSemCodigo() throws Exception {
        assertThatThrownBy(() -> leitor.deArquivo("x.zip", "não é zip".getBytes())).hasMessageContaining(".zip");
        assertThatThrownBy(() -> leitor.deArquivo("x.zip", zip(Map.of("leia.txt", "oi")))).hasMessageContaining("Nenhum arquivo de código");
    }

    @ParameterizedTest
    @CsvSource({
            "src/test/java/ContaTest.java, true",
            "ContaTests.java, true",
            "test_conta.py, true",
            "conta_test.go, true",
            "web/conta.spec.ts, true",
            "app/__tests__/x.js, true",
            "src/Contest.java, false",
            "src/main/java/Testador.java, false",
            "latest.py, false"
    })
    void detectaArquivosDeTeste(String caminho, boolean esperado) {
        assertThat(LeitorEntrada.ehArquivoDeTeste(caminho)).isEqualTo(esperado);
    }

    @Test
    void normalizaCaminhos() {
        assertThat(LeitorEntrada.normalizarCaminho("a\\b/./c.java")).contains("a/b/c.java");
        assertThat(LeitorEntrada.normalizarCaminho("/etc/passwd")).isEmpty();
        assertThat(LeitorEntrada.normalizarCaminho("C:/x.java")).isEmpty();
        assertThat(LeitorEntrada.normalizarCaminho("a/../../x.java")).isEmpty();
        assertThat(LeitorEntrada.sanitizarNome("../../meu arquivo$.java")).isEqualTo("meu_arquivo_.java");
    }

    static byte[] zip(Map<String, String> arquivos) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (var e : arquivos.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}
