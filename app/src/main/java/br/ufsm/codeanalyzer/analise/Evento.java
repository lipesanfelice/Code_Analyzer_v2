package br.ufsm.codeanalyzer.analise;

import java.time.Instant;

/**
 * Evento de progresso de uma análise, enviado à interface em tempo real (SSE).
 *
 * @param id        número sequencial (permite retomar a conexão a partir do último evento recebido)
 * @param tipo      categoria do evento
 * @param arquivo   índice do arquivo relacionado, ou null
 * @param progresso progresso geral da análise, de 0 a 100
 */
public record Evento(long id, Instant instante, Tipo tipo, String mensagem, Integer arquivo, int progresso) {

    public enum Tipo {
        /** Mudança na situação geral da análise. */
        STATUS,
        /** Um arquivo entrou em uma nova etapa. */
        ETAPA,
        /** Terminou uma execução dos testes gerados. */
        TENTATIVA,
        /** Um arquivo terminou de ser processado (a interface deve buscar o resultado). */
        ARQUIVO,
        /** A análise terminou (concluída, com falha ou cancelada). Último evento enviado. */
        FIM
    }
}
