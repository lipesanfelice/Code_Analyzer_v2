package br.ufsm.codeanalyzer.entrada;

import java.util.List;

/**
 * Resultado da leitura do que o usuário enviou.
 *
 * @param fontes    todos os arquivos de código do projeto (usados como contexto e na compilação)
 * @param alvos     arquivos que serão analisados e receberão testes
 * @param ignorados descrições dos arquivos descartados e o motivo
 */
public record EntradaProjeto(List<ArquivoFonte> fontes, List<ArquivoFonte> alvos, List<String> ignorados) {

    public EntradaProjeto {
        fontes = List.copyOf(fontes);
        alvos = List.copyOf(alvos);
        ignorados = List.copyOf(ignorados);
    }
}
