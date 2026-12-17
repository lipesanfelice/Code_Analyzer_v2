package br.ufsm.codeanalyzer.analise;

import br.ufsm.codeanalyzer.execucao.CasoTeste;
import br.ufsm.codeanalyzer.execucao.Cobertura;
import br.ufsm.codeanalyzer.execucao.Situacao;
import br.ufsm.codeanalyzer.metricas.MetricasCodigo;
import br.ufsm.codeanalyzer.metricas.MetricasTestes;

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
        boolean executandoTestes,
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
            ExecucaoManual execucaoManual,
            List<Tentativa> tentativas,
            String erro,
            MetricasCodigo metricas,
            MetricasTestes metricasTestes) {
    }

    public record Execucao(
            Situacao situacao,
            String resumo,
            String saida,
            Integer testesExecutados,
            Integer testesFalharam,
            Cobertura cobertura,
            List<CasoTeste> casos) {
    }

    /** Última execução disparada pelo usuário na aba "Executar testes". */
    public record ExecucaoManual(
            Instant executadaEm,
            List<String> selecao,
            Execucao resultado) {
    }
}
