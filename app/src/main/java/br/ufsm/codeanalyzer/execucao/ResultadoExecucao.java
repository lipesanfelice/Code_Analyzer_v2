package br.ufsm.codeanalyzer.execucao;

import java.util.List;

/**
 * Resultado de uma execução dos testes gerados.
 *
 * @param testesExecutados quantidade de testes executados (null se desconhecido)
 * @param testesFalharam   quantidade de testes que falharam (null se desconhecido)
 * @param cobertura        cobertura medida (null quando não disponível)
 * @param casos            resultado de cada caso de teste (vazio quando não foi possível obtê-los)
 */
public record ResultadoExecucao(
        Situacao situacao,
        String saida,
        Integer testesExecutados,
        Integer testesFalharam,
        Cobertura cobertura,
        List<CasoTeste> casos) {

    public ResultadoExecucao {
        casos = casos == null ? List.of() : List.copyOf(casos);
    }

    public ResultadoExecucao(Situacao situacao, String saida, Integer testesExecutados, Integer testesFalharam,
                             Cobertura cobertura) {
        this(situacao, saida, testesExecutados, testesFalharam, cobertura, List.of());
    }

    public static ResultadoExecucao naoExecutado(String motivo) {
        return new ResultadoExecucao(Situacao.NAO_EXECUTADO, motivo, null, null, null);
    }

    public boolean sucesso() {
        return situacao == Situacao.APROVADO;
    }

    /** Descrição curta, usada nos eventos de progresso e no prompt de explicação. */
    public String resumo() {
        String base = switch (situacao) {
            case APROVADO -> "todos os testes passaram";
            case REPROVADO -> "há testes falhando";
            case ERRO_COMPILACAO -> "o arquivo de teste não compila";
            case FONTE_NAO_COMPILA -> "o código enviado não compila isoladamente";
            case TEMPO_ESGOTADO -> "tempo limite excedido";
            case NAO_EXECUTADO -> "testes não executados";
        };
        if (testesExecutados != null) {
            base += " (" + testesExecutados + " executado(s)"
                    + (testesFalharam != null && testesFalharam > 0 ? ", " + testesFalharam + " falha(s)" : "") + ")";
        }
        if (cobertura != null) {
            base += "; cobertura de linhas " + String.valueOf(cobertura.percentualLinhas()).replace('.', ',') + "%";
        }
        return base;
    }
}
