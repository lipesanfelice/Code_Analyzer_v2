package br.ufsm.codeanalyzer.execucao;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Cobertura do arquivo testado, medida com JaCoCo.
 *
 * @param linhasCobertas      números das linhas totalmente cobertas
 * @param linhasParciais      linhas com ramos (if/switch) parcialmente cobertos
 * @param linhasNaoCobertas   linhas não executadas pelos testes
 */
public record Cobertura(
        int totalLinhas,
        int linhasExecutadas,
        int totalRamos,
        int ramosExecutados,
        int totalMetodos,
        int metodosExecutados,
        List<Integer> linhasCobertas,
        List<Integer> linhasParciais,
        List<Integer> linhasNaoCobertas,
        List<MetodoCobertura> metodos) {

    public Cobertura {
        linhasCobertas = List.copyOf(linhasCobertas);
        linhasParciais = List.copyOf(linhasParciais);
        linhasNaoCobertas = List.copyOf(linhasNaoCobertas);
        metodos = List.copyOf(metodos);
    }

    /**
     * Monta a cobertura a partir dos conjuntos de linhas. Uma linha que aparece como coberta e como
     * não coberta (ex.: dois blocos na mesma linha) é considerada parcial.
     */
    public static Cobertura dasLinhas(Set<Integer> cobertas, Set<Integer> naoCobertas,
                                      int totalRamos, int ramosExecutados, List<MetodoCobertura> metodos) {
        TreeSet<Integer> parciais = new TreeSet<>(cobertas);
        parciais.retainAll(naoCobertas);
        TreeSet<Integer> somenteCobertas = new TreeSet<>(cobertas);
        somenteCobertas.removeAll(parciais);
        TreeSet<Integer> somenteNaoCobertas = new TreeSet<>(naoCobertas);
        somenteNaoCobertas.removeAll(parciais);
        int total = somenteCobertas.size() + parciais.size() + somenteNaoCobertas.size();
        int executadas = somenteCobertas.size() + parciais.size();
        int metodosExecutados = (int) metodos.stream().filter(m -> m.linhasExecutadas() > 0).count();
        return new Cobertura(total, executadas, totalRamos, ramosExecutados, metodos.size(), metodosExecutados,
                List.copyOf(somenteCobertas), List.copyOf(parciais), List.copyOf(somenteNaoCobertas), metodos);
    }

    public double percentualLinhas() {
        return percentual(linhasExecutadas, totalLinhas);
    }

    public double percentualRamos() {
        return percentual(ramosExecutados, totalRamos);
    }

    public double percentualMetodos() {
        return percentual(metodosExecutados, totalMetodos);
    }

    private static double percentual(int parte, int total) {
        return total == 0 ? 100.0 : Math.round(parte * 1000.0 / total) / 10.0;
    }

    /** Cobertura por método. */
    public record MetodoCobertura(String classe, String nome, int linha, int totalLinhas, int linhasExecutadas) {
    }
}
