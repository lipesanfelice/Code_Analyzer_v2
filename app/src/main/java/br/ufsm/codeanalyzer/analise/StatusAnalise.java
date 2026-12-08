package br.ufsm.codeanalyzer.analise;

/** Situação geral de uma análise. */
public enum StatusAnalise {
    NA_FILA, EM_ANDAMENTO, CONCLUIDA, FALHOU, CANCELADA;

    public boolean terminal() {
        return this == CONCLUIDA || this == FALHOU || this == CANCELADA;
    }
}
