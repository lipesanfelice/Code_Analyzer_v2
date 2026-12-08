package br.ufsm.codeanalyzer.entrada;

/** Entrada enviada pelo usuário não pode ser processada (mensagem exibida na interface). */
public class EntradaInvalidaException extends RuntimeException {

    public EntradaInvalidaException(String mensagem) {
        super(mensagem);
    }
}
