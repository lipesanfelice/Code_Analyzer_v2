package br.ufsm.codeanalyzer.analise;

import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.entrada.EntradaProjeto;
import br.ufsm.codeanalyzer.linguagem.Linguagem;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PromptsTest {

    final ArquivoFonte alvo = new ArquivoFonte("app/Conta.java", Linguagem.JAVA, "package app;\npublic class Conta {}");

    @Test
    void geracaoIncluiCodigoAnaliseContextoEConvencoes() {
        ArquivoFonte vizinho = new ArquivoFonte("app/Cliente.java", Linguagem.JAVA, "public class Cliente {}");
        ArquivoFonte outraLinguagem = new ArquivoFonte("web/x.js", Linguagem.JAVASCRIPT, "segredo()");
        String prompt = Prompts.usuarioGeracao(alvo, new EntradaProjeto(List.of(alvo, vizinho, outraLinguagem), List.of(alvo), List.of()),
                "## Prioridades\n1. saque");

        assertThat(prompt).contains("```java\npackage app;").contains("app/Cliente.java").contains("Prioridades")
                .contains("ContaTest").doesNotContain("segredo()");
        assertThat(Prompts.sistemaGeracao(Linguagem.JAVA)).contains("JUnit 5");
    }

    @Test
    void contextoRespeitaOLimiteEPriorizaAMesmaPasta() {
        List<ArquivoFonte> fontes = new ArrayList<>(List.of(alvo));
        fontes.add(new ArquivoFonte("outro/Longe.java", Linguagem.JAVA, "class Longe {}"));
        fontes.add(new ArquivoFonte("app/Perto.java", Linguagem.JAVA, "class Perto {}"));
        for (int i = 0; i < 10; i++) {
            fontes.add(new ArquivoFonte("grande/G" + i + ".java", Linguagem.JAVA, "x".repeat(5_000)));
        }
        String contexto = Prompts.contexto(alvo, fontes);

        assertThat(contexto.length()).isLessThan(Prompts.MAX_CONTEXTO + 200);
        assertThat(contexto.indexOf("app/Perto.java")).isLessThan(contexto.indexOf("outro/Longe.java"));
        assertThat(contexto).contains("omitido(s) por tamanho");
    }

    @Test
    void correcaoEnviaOFinalDaSaidaDoTerminal() {
        String saida = "início-irrelevante\n" + "x".repeat(Prompts.MAX_SAIDA_ERRO) + "\nERRO FINAL";
        String prompt = Prompts.usuarioCorrecao(alvo, "class ContaTest {}", saida);

        assertThat(prompt).contains("ERRO FINAL").doesNotContain("início-irrelevante").contains("início omitido");
    }
}
