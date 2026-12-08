package br.ufsm.codeanalyzer.ia;

/** Falha ao se comunicar com o provedor de IA. */
public class IaException extends RuntimeException {

    private final boolean fatal;

    public IaException(String mensagem) {
        this(mensagem, false, null);
    }

    public IaException(String mensagem, Throwable causa) {
        this(mensagem, false, causa);
    }

    public IaException(String mensagem, boolean fatal, Throwable causa) {
        super(mensagem, causa);
        this.fatal = fatal;
    }

    /**
     * Indica um erro que se repetiria em qualquer chamada (chave inválida, modelo inexistente,
     * IA não configurada): não adianta continuar processando os demais arquivos.
     */
    public boolean fatal() {
        return fatal;
    }
}
