package br.ufsm.codeanalyzer.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Configurações da aplicação (prefixo {@code app} no application.yml).
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @Valid @NotNull Ia ia,
        @Valid @NotNull Execucao execucao,
        @Valid @NotNull Entrada entrada,
        @Valid @NotNull Jobs jobs) {

    public record Ia(
            @DefaultValue("groq") String provedor,
            String baseUrl,
            String apiKey,
            String modelo,
            @DefaultValue("0.2") @DecimalMin("0.0") @DecimalMax("2.0") double temperatura,
            @DefaultValue("120s") Duration timeout,
            @DefaultValue("3") @Min(1) int maxTentativas,
            @DefaultValue("true") boolean gerarExplicacoes) {
    }

    public record Execucao(
            @DefaultValue("true") boolean habilitada,
            @DefaultValue("3") @Min(1) int maxTentativas,
            @DefaultValue("90s") Duration timeout,
            @DefaultValue("20000") @Min(1000) int maxSaidaCaracteres) {
    }

    public record Entrada(
            @DefaultValue("15") @Min(1) int maxArquivos,
            @DefaultValue("200000") @Min(1) long maxBytesPorArquivo,
            @DefaultValue("20000000") @Min(1) long maxBytesDescompactados) {
    }

    public record Jobs(
            String diretorioTrabalho,
            @DefaultValue("2h") Duration tempoDeVida,
            @DefaultValue("2") @Min(1) int maxConcorrentes,
            @DefaultValue("20") @Min(0) int maxNaFila) {
    }
}
