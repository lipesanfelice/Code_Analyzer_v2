package br.ufsm.codeanalyzer;

import br.ufsm.codeanalyzer.config.AppProperties;

import java.time.Duration;

/** Configurações para testes, equivalentes aos valores padrão do application.yml. */
public final class Configuracoes {

    private Configuracoes() {
    }

    public static AppProperties padrao() {
        return com(Duration.ofSeconds(60), 3);
    }

    public static AppProperties com(Duration timeoutExecucao, int maxTentativas) {
        return new AppProperties(
                new AppProperties.Ia("groq", null, "chave-de-teste", null, 0.2, Duration.ofSeconds(30), 3, true, 16384),
                new AppProperties.Execucao(true, maxTentativas, timeoutExecucao, 20_000),
                new AppProperties.Entrada(15, 200_000, 20_000_000),
                new AppProperties.Jobs(null, Duration.ofHours(2), 2, 20));
    }
}
