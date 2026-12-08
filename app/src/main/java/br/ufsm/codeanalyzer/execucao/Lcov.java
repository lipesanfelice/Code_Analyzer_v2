package br.ufsm.codeanalyzer.execucao;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Leitura do formato LCOV (usado pelo executor de testes do Node.js). */
final class Lcov {

    private Lcov() {
    }

    /**
     * Converte o registro do arquivo cujo caminho (linha {@code SF:}) satisfaz {@code arquivo}.
     *
     * @return null se o arquivo não estiver no relatório
     */
    static Cobertura converter(String lcov, Predicate<String> arquivo) {
        boolean dentro = false;
        Set<Integer> cobertas = new HashSet<>();
        Set<Integer> naoCobertas = new HashSet<>();
        Map<String, Integer> linhaFuncao = new HashMap<>();
        Map<String, Integer> chamadasFuncao = new HashMap<>();
        int totalRamos = 0;
        int ramosExecutados = 0;
        boolean encontrado = false;

        for (String bruta : lcov.split("\n")) {
            String linha = bruta.strip();
            if (linha.startsWith("SF:")) {
                dentro = !encontrado && arquivo.test(linha.substring(3).replace('\\', '/'));
                encontrado |= dentro;
                continue;
            }
            if (!dentro) {
                continue;
            }
            if (linha.equals("end_of_record")) {
                dentro = false;
            } else if (linha.startsWith("DA:")) {
                String[] p = linha.substring(3).split(",");
                int n = Integer.parseInt(p[0]);
                (Long.parseLong(p[1]) > 0 ? cobertas : naoCobertas).add(n);
            } else if (linha.startsWith("BRDA:")) {
                String[] p = linha.substring(5).split(",");
                totalRamos++;
                boolean executado = !p[3].equals("-") && Long.parseLong(p[3]) > 0;
                if (executado) {
                    ramosExecutados++;
                } else {
                    // a linha do ramo não percorrido fica marcada como parcial
                    naoCobertas.add(Integer.parseInt(p[0]));
                }
            } else if (linha.startsWith("FN:")) {
                String[] p = linha.substring(3).split(",", 2);
                linhaFuncao.put(p[1], Integer.parseInt(p[0]));
            } else if (linha.startsWith("FNDA:")) {
                String[] p = linha.substring(5).split(",", 2);
                chamadasFuncao.merge(p[1], (int) Math.min(Integer.MAX_VALUE, Long.parseLong(p[0])), Integer::sum);
            }
        }
        if (!encontrado) {
            return null;
        }
        List<Cobertura.MetodoCobertura> metodos = new ArrayList<>();
        linhaFuncao.forEach((nome, inicio) -> {
            if (nome.isBlank() || nome.equals("<anonymous>") || nome.startsWith("anonymous")) {
                return;
            }
            boolean chamada = chamadasFuncao.getOrDefault(nome, 0) > 0;
            metodos.add(new Cobertura.MetodoCobertura("", nome, inicio, 1, chamada ? 1 : 0));
        });
        metodos.sort((a, b) -> Integer.compare(a.linha(), b.linha()));
        // linhas com ramo perdido mas executadas ficam como parciais (interseção tratada em dasLinhas)
        return Cobertura.dasLinhas(cobertas, naoCobertas, totalRamos, ramosExecutados, metodos);
    }
}
