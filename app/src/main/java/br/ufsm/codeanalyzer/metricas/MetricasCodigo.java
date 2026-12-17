package br.ufsm.codeanalyzer.metricas;

import java.util.List;

/**
 * Métricas de software de um arquivo, calculadas pela análise estática do código
 * ({@link CalculadoraMetricas}), sem uso da IA.
 *
 * @param linhasTotais           linhas do arquivo
 * @param linhasCodigo           linhas com código (mesmo que também tenham comentário)
 * @param linhasComentario       linhas só com comentário (inclui docstrings de Python)
 * @param linhasEmBranco         linhas vazias
 * @param complexidadeTotal      complexidade ciclomática do arquivo (soma das funções, mais o código fora delas)
 * @param complexidadeMedia      média da complexidade ciclomática por função (0 sem funções)
 * @param complexidadeMaxima     maior complexidade ciclomática de uma função
 * @param aninhamentoMaximo      maior profundidade de blocos aninhados dentro de uma função
 * @param halstead               métricas de Halstead do arquivo
 * @param indiceManutenibilidade índice de manutenibilidade de 0 a 100 (fórmula do Visual Studio);
 *                               {@code null} se o arquivo não tiver código
 * @param funcoes                funções e métodos encontrados, na ordem do arquivo
 */
public record MetricasCodigo(
        int linhasTotais,
        int linhasCodigo,
        int linhasComentario,
        int linhasEmBranco,
        int complexidadeTotal,
        double complexidadeMedia,
        int complexidadeMaxima,
        int aninhamentoMaximo,
        Halstead halstead,
        Double indiceManutenibilidade,
        List<Funcao> funcoes) {

    public MetricasCodigo {
        funcoes = List.copyOf(funcoes);
    }

    /**
     * Uma função ou método.
     *
     * @param nome         nome (com a classe, quando escrito no próprio cabeçalho, ex.: {@code Conta::sacar})
     * @param linhaInicio  linha do nome da função (a partir de 1)
     * @param linhaFim     última linha do corpo
     * @param linhas       linhas com código dentro da função
     * @param parametros   quantidade de parâmetros (sem {@code self}/{@code this})
     * @param complexidade complexidade ciclomática (1 + pontos de decisão do próprio corpo)
     * @param aninhamento  maior profundidade de blocos dentro do corpo (0 = sem blocos internos)
     */
    public record Funcao(
            String nome,
            int linhaInicio,
            int linhaFim,
            int linhas,
            int parametros,
            int complexidade,
            int aninhamento,
            Double indiceManutenibilidade) {
    }

    /**
     * Métricas de Halstead, a partir da contagem de operadores (palavras reservadas e símbolos)
     * e operandos (identificadores e literais).
     */
    public record Halstead(
            int operadoresDistintos,
            int operandosDistintos,
            int totalOperadores,
            int totalOperandos,
            int vocabulario,
            int tamanho,
            double volume,
            double dificuldade,
            double esforco,
            double bugsEstimados) {
    }
}
