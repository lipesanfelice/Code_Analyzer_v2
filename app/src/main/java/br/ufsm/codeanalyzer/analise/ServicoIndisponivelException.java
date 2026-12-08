package br.ufsm.codeanalyzer.analise;

/** A análise não pode ser aceita agora (fila cheia ou IA não configurada). */
public class ServicoIndisponivelException extends RuntimeException {

    public ServicoIndisponivelException(String mensagem) {
        super(mensagem);
    }
}
