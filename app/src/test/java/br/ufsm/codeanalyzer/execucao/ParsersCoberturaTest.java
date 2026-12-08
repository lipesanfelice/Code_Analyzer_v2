package br.ufsm.codeanalyzer.execucao;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ParsersCoberturaTest {

    @Test
    void lcovConsideraSomenteOArquivoPedido() {
        String lcov = """
                SF:/tmp/x/teste.test.js
                DA:1,1
                end_of_record
                SF:/tmp/x/soma.js
                FN:1,soma
                FNDA:2,soma
                FN:8,nunca
                FNDA:0,nunca
                DA:1,2
                DA:2,2
                DA:3,0
                DA:8,0
                BRDA:2,0,0,2
                BRDA:2,0,1,0
                end_of_record
                """;
        Cobertura c = Lcov.converter(lcov, sf -> sf.endsWith("/soma.js"));

        assertThat(c.linhasCobertas()).containsExactly(1);
        assertThat(c.linhasParciais()).containsExactly(2);
        assertThat(c.linhasNaoCobertas()).containsExactly(3, 8);
        assertThat(c.totalRamos()).isEqualTo(2);
        assertThat(c.ramosExecutados()).isEqualTo(1);
        assertThat(c.metodos()).extracting(Cobertura.MetodoCobertura::nome).containsExactly("soma", "nunca");
        assertThat(c.metodosExecutados()).isEqualTo(1);
        assertThat(Lcov.converter(lcov, sf -> sf.endsWith("outro.js"))).isNull();
    }

    @Test
    void perfilGoIgnoraChaveDeFechamentoCompartilhada() {
        String fonte = "package calc\n\nfunc Max(a, b int) int {\n\tif a > b {\n\t\treturn a\n\t}\n\treturn b\n}\n";
        String perfil = """
                mode: set
                usuario/calc/calc.go:3.24,4.11 1 1
                usuario/calc/calc.go:4.11,6.3 1 0
                usuario/calc/calc.go:7.2,7.10 1 1
                outro/arquivo.go:1.1,2.2 1 1
                """;
        Cobertura c = ExecutorGo.converterPerfil(perfil, "usuario/calc/calc.go", fonte);

        assertThat(c.linhasCobertas()).containsExactly(3, 7);
        assertThat(c.linhasParciais()).containsExactly(4);
        assertThat(c.linhasNaoCobertas()).containsExactly(5, 6);
        assertThat(c.metodos()).singleElement().satisfies(m -> {
            assertThat(m.nome()).isEqualTo("Max");
            assertThat(m.linhasExecutadas()).isEqualTo(3);
        });
    }

    @Test
    void jsonDoCoveragePy() throws Exception {
        String json = """
                {"files": {"conta.py": {
                  "executed_lines": [1, 2, 4],
                  "missing_lines": [3, 7],
                  "missing_branches": [[2, 3]],
                  "summary": {"num_branches": 2, "covered_branches": 1},
                  "functions": {
                    "sacar": {"executed_lines": [2, 4], "missing_lines": [3]},
                    "Conta.nunca": {"executed_lines": [], "missing_lines": [7]},
                    "": {"executed_lines": [1], "missing_lines": []}
                  }
                }}}
                """;
        Cobertura c = ExecutorPython.converterCoberturaJson(new ObjectMapper().readTree(json));

        assertThat(c.linhasCobertas()).containsExactly(1, 4);
        assertThat(c.linhasParciais()).containsExactly(2);
        assertThat(c.linhasNaoCobertas()).containsExactly(3, 7);
        assertThat(c.percentualRamos()).isEqualTo(50.0);
        assertThat(c.metodos()).extracting(Cobertura.MetodoCobertura::classe, Cobertura.MetodoCobertura::nome)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("", "sacar"), org.assertj.core.groups.Tuple.tuple("Conta", "nunca"));
    }

    @Test
    void percentuais() {
        Cobertura c = Cobertura.dasLinhas(Set.of(1, 2, 3), Set.of(4), 0, 0, List.of());
        assertThat(c.percentualLinhas()).isEqualTo(75.0);
        assertThat(c.percentualRamos()).isEqualTo(100.0);
    }
}
