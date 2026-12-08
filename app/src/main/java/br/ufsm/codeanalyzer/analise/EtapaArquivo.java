package br.ufsm.codeanalyzer.analise;

/** Etapa em que se encontra o processamento de um arquivo. */
public enum EtapaArquivo {
    PENDENTE(0), ANALISANDO(0.05), GERANDO(0.25), EXECUTANDO(0.5), CORRIGINDO(0.65), EXPLICANDO(0.85),
    CONCLUIDO(1), ERRO(1), CANCELADO(1);

    /** Fração aproximada do trabalho do arquivo já realizada ao entrar nesta etapa. */
    private final double fracao;

    EtapaArquivo(double fracao) {
        this.fracao = fracao;
    }

    double fracao() {
        return fracao;
    }

    public boolean finalizada() {
        return this == CONCLUIDO || this == ERRO || this == CANCELADO;
    }
}
