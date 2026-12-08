package br.ufsm.codeanalyzer.execucao;

import java.util.function.Supplier;

/**
 * Detecta uma única vez (de forma preguiçosa e segura entre threads) se uma ferramenta externa
 * está instalada, evitando executar "--version" a cada análise.
 */
final class Deteccao<T> {

    private final Supplier<T> detector;
    private volatile boolean feita;
    private T valor;

    Deteccao(Supplier<T> detector) {
        this.detector = detector;
    }

    T obter() {
        if (!feita) {
            synchronized (this) {
                if (!feita) {
                    valor = detector.get();
                    feita = true;
                }
            }
        }
        return valor;
    }
}
