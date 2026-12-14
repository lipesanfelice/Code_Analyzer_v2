package br.ufsm.codeanalyzer.execucao;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Resultado de um caso de teste individual.
 *
 * @param id        identificador usado para executar este teste novamente de forma isolada. Casos
 *                  podem compartilhar o mesmo id (ex.: invocações de um teste parametrizado ou
 *                  subtestes em Go, que só podem ser selecionados pelo teste de nível superior)
 * @param nome      nome exibido
 * @param grupo     classe, suíte ou {@code describe} que contém o teste (vazio se nenhum)
 * @param status    resultado
 * @param duracaoMs duração em milissegundos (null se desconhecida)
 * @param mensagem  mensagem de falha ou motivo de ter sido ignorado (null se não houver)
 */
public record CasoTeste(String id, String nome, String grupo, Status status, Double duracaoMs, String mensagem) {

    /** Tamanho máximo da mensagem guardada por caso. */
    static final int MAX_MENSAGEM = 4000;

    public enum Status {
        PASSOU, FALHOU, ERRO, IGNORADO;

        public boolean problema() {
            return this == FALHOU || this == ERRO;
        }
    }

    public CasoTeste {
        grupo = grupo == null ? "" : grupo;
        mensagem = limitar(mensagem);
    }

    static String limitar(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String t = texto.strip();
        return t.length() <= MAX_MENSAGEM ? t : t.substring(0, MAX_MENSAGEM) + "\n[…]";
    }

    /** Ids distintos, na ordem em que aparecem. */
    public static List<String> ids(List<CasoTeste> casos) {
        Set<String> r = new LinkedHashSet<>();
        casos.forEach(c -> r.add(c.id()));
        return new ArrayList<>(r);
    }
}
