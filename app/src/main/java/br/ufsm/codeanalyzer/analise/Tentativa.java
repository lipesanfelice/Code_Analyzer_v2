package br.ufsm.codeanalyzer.analise;

import br.ufsm.codeanalyzer.execucao.Situacao;

/** Uma execução dos testes gerados (a primeira ou uma após correção pela IA). */
public record Tentativa(int numero, Situacao situacao, String resumo, String saida) {
}
