package br.ufsm.codeanalyzer.analise;

import br.ufsm.codeanalyzer.config.AppProperties;
import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.entrada.EntradaInvalidaException;
import br.ufsm.codeanalyzer.execucao.Arquivos;
import br.ufsm.codeanalyzer.execucao.ExecutorTestes;
import br.ufsm.codeanalyzer.execucao.ResultadoExecucao;
import br.ufsm.codeanalyzer.execucao.Situacao;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;

/**
 * Executa sob demanda, depois de a análise terminar, todos os testes gerados ou apenas os
 * selecionados pelo usuário (aba "Executar testes" da interface). Não usa a IA.
 */
@Service
public class ExecucaoTestes {

    private static final Logger log = LoggerFactory.getLogger(ExecucaoTestes.class);
    static final int MAX_TESTES_SELECIONADOS = 500;
    static final int MAX_TAMANHO_ID = 1000;

    private final PipelineAnalise pipeline;
    private final GerenciadorAnalises gerenciador;
    private final AppProperties props;
    /** Limita as execuções manuais simultâneas no servidor todo. */
    private final Semaphore vagas;

    public ExecucaoTestes(PipelineAnalise pipeline, GerenciadorAnalises gerenciador, AppProperties props) {
        this.pipeline = pipeline;
        this.gerenciador = gerenciador;
        this.props = props;
        this.vagas = new Semaphore(Math.max(1, props.jobs().maxConcorrentes()));
    }

    /** Pedido para um arquivo: {@code testes} vazio executa todos os testes do arquivo. */
    public record Pedido(int indice, List<String> testes) {
        public Pedido {
            testes = testes == null ? List.of() : testes;
        }
    }

    /** Motivo de o arquivo não poder ser executado agora; vazio se puder. */
    public Optional<String> impedimento(Analise analise, int i) {
        ArquivoFonte alvo = analise.alvo(i);
        if (!props.execucao().habilitada()) {
            return Optional.of("A execução dos testes está desabilitada neste servidor.");
        }
        if (analise.codigoTeste(i) == null) {
            return Optional.of("Não há testes gerados para " + alvo.caminho() + ".");
        }
        Optional<ExecutorTestes> executor = pipeline.executorPara(alvo);
        if (executor.isEmpty()) {
            return Optional.of("Ainda não há executor para " + alvo.linguagem().nome() + ".");
        }
        if (!executor.get().disponivel()) {
            return Optional.of("As ferramentas de " + alvo.linguagem().nome() + " não estão instaladas neste servidor.");
        }
        return Optional.empty();
    }

    /**
     * Executa os pedidos, um arquivo por vez, e guarda o resultado de cada um na análise.
     * Sem pedidos, executa todos os testes de todos os arquivos executáveis.
     *
     * @throws EntradaInvalidaException       pedido inválido
     * @throws IllegalStateException          análise em andamento ou com outra execução manual ativa
     * @throws ServicoIndisponivelException   servidor ocupado com outras execuções
     */
    public void executar(Analise analise, List<Pedido> pedidos) {
        if (!analise.status().terminal()) {
            throw new IllegalStateException("Aguarde a análise terminar para executar os testes.");
        }
        Map<Integer, List<String>> porArquivo = validar(analise, pedidos == null ? List.of() : pedidos);
        if (porArquivo.isEmpty()) {
            throw new EntradaInvalidaException("Nenhum arquivo desta análise tem testes que possam ser executados.");
        }
        if (!analise.iniciarExecucaoManual()) {
            throw new IllegalStateException("Já há uma execução de testes em andamento nesta análise.");
        }
        try {
            if (!vagas.tryAcquire()) {
                throw new ServicoIndisponivelException("O servidor está ocupado executando outros testes. Tente novamente em instantes.");
            }
            try {
                porArquivo.forEach((i, selecao) -> analise.definirExecucaoManual(i, executarArquivo(analise, i, selecao), selecao));
            } finally {
                vagas.release();
            }
        } finally {
            analise.encerrarExecucaoManual();
        }
    }

    private Map<Integer, List<String>> validar(Analise analise, List<Pedido> pedidos) {
        Map<Integer, List<String>> r = new LinkedHashMap<>();
        if (pedidos.isEmpty()) {
            for (int i = 0; i < analise.quantidadeArquivos(); i++) {
                if (impedimento(analise, i).isEmpty() && analise.situacaoExecucao(i) != Situacao.FONTE_NAO_COMPILA) {
                    r.put(i, List.of());
                }
            }
            return r;
        }
        for (Pedido p : pedidos) {
            if (p.indice() < 0 || p.indice() >= analise.quantidadeArquivos()) {
                throw new EntradaInvalidaException("Arquivo inexistente na análise: " + p.indice() + ".");
            }
            Optional<String> motivo = impedimento(analise, p.indice());
            if (motivo.isPresent()) {
                throw new EntradaInvalidaException(motivo.get());
            }
            if (p.testes().size() > MAX_TESTES_SELECIONADOS) {
                throw new EntradaInvalidaException("Selecione no máximo " + MAX_TESTES_SELECIONADOS + " testes por arquivo.");
            }
            LinkedHashSet<String> testes = new LinkedHashSet<>(r.getOrDefault(p.indice(), List.of()));
            for (String id : p.testes()) {
                if (id == null || id.isBlank() || id.length() > MAX_TAMANHO_ID || id.chars().anyMatch(Character::isISOControl)) {
                    throw new EntradaInvalidaException("Identificador de teste inválido.");
                }
                testes.add(id);
            }
            r.put(p.indice(), new ArrayList<>(testes));
        }
        return r;
    }

    private ResultadoExecucao executarArquivo(Analise analise, int i, List<String> selecao) {
        ExecutorTestes executor = pipeline.executorPara(analise.alvo(i)).orElseThrow();
        Path dir = gerenciador.diretorioTrabalho().resolve(UUID.randomUUID().toString());
        try {
            Files.createDirectories(dir);
            return executor.executar(dir, analise.projeto(), analise.alvo(i), analise.codigoTeste(i), selecao);
        } catch (IOException e) {
            return ResultadoExecucao.naoExecutado("Falha ao criar o diretório de execução: " + e.getMessage());
        } catch (RuntimeException e) {
            log.error("Erro no executor {}", executor.getClass().getSimpleName(), e);
            return ResultadoExecucao.naoExecutado("Erro interno ao executar os testes: " + e.getMessage());
        } finally {
            Arquivos.apagar(dir);
        }
    }
}
