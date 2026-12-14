package br.ufsm.codeanalyzer.analise;

import br.ufsm.codeanalyzer.execucao.Cobertura;
import br.ufsm.codeanalyzer.execucao.Situacao;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

class ExportadorRelatorioTest {

    @Test
    void geraRelatorioEArquivosDeTesteSemColisaoDeNomes() throws Exception {
        Cobertura c = Cobertura.dasLinhas(java.util.Set.of(1, 2, 3), java.util.Set.of(4), 2, 1, List.of());
        AnaliseDto.Execucao exec = new AnaliseDto.Execucao(Situacao.APROVADO, "todos os testes passaram", "", 3, 0, c,
                List.of(new br.ufsm.codeanalyzer.execucao.CasoTeste("a.UtilTest#soma()", "soma()", "UtilTest",
                        br.ufsm.codeanalyzer.execucao.CasoTeste.Status.PASSOU, 12.5, null)));
        AnaliseDto.Arquivo a = new AnaliseDto.Arquivo(0, "a/Util.java", "java", "Java", EtapaArquivo.CONCLUIDO, "",
                "## Resumo\nok", "UtilTest.java", "class UtilTest {}", "## Lacunas\nnada", "JUnit", exec, null,
                List.of(new Tentativa(1, Situacao.APROVADO, "todos os testes passaram", "")), null);
        AnaliseDto.Arquivo b = new AnaliseDto.Arquivo(1, "a/Util.java", "java", "Java", EtapaArquivo.ERRO, "",
                null, "UtilTest.java", "class UtilTest2 {}", null, null, null, null, List.of(), "HTTP 413");
        AnaliseDto dto = new AnaliseDto("12345678-abc", StatusAnalise.CONCLUIDA, 100, "Projeto p.zip", "groq / m",
                Instant.now(), Instant.now(), Instant.now(), null, List.of("x.md (ignorado)"), false, List.of(a, b));

        List<String> nomes = new ArrayList<>();
        String relatorio = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(ExportadorRelatorio.zip(dto)))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                nomes.add(e.getName());
                if (e.getName().equals("RELATORIO.md")) {
                    relatorio = new String(zip.readAllBytes());
                }
            }
        }
        assertThat(nomes).containsExactly("RELATORIO.md", "testes/a/UtilTest.java", "testes/a/2-UtilTest.java");
        assertThat(relatorio)
                .contains("| `a/Util.java` | ✅ Aprovado | 3/3 passaram | 75,0% | 50,0% | 1 |")
                .contains("#### Resumo")          // títulos da IA rebaixados
                .contains("**Erro:** HTTP 413")
                .contains("x.md (ignorado)");
    }
}
