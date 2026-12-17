package br.ufsm.codeanalyzer.metricas;

/**
 * Métricas do arquivo de testes gerado.
 *
 * @param linhasCodigo linhas com código no arquivo de testes
 * @param assercoes    verificações encontradas (assert, expect, assertEquals, t.Errorf...)
 */
public record MetricasTestes(int linhasCodigo, int assercoes) {
}
