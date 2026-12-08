package br.ufsm.codeanalyzer.analise;

import br.ufsm.codeanalyzer.execucao.Cobertura;
import br.ufsm.codeanalyzer.execucao.Situacao;

import java.time.Instant;
import java.util.List;

/** Fotografia imutável de uma análise, devolvida pela API. */
public record AnaliseDto(
        String id,
        StatusAnalise status,
        int progresso,
        String origem,
        String modeloIa,
        Instant criadaEm,
        Instant iniciadaEm,
        Instant concluidaEm,
        String erro,
        List<String> ignorados,
        List<Arquivo> arquivos) {

    public record Arquivo(
            int indice,
            String caminho,
            String linguagem,
            String linguagemNome,
            EtapaArquivo etapa,
            String codigoFonte,
            String analise,
            String nomeArquivoTeste,
            String codigoTeste,
            String explicacao,
            String ferramenta,
            Execucao execucao,
            List<Tentativa> tentativas,
            String erro) {
    }

    public record Execucao(
            Situacao situacao,
            String resumo,
            String saida,
            Integer testesExecutados,
            Integer testesFalharam,
            Cobertura cobertura) {
    }
}
