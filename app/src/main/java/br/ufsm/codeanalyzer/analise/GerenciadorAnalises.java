package br.ufsm.codeanalyzer.analise;

import br.ufsm.codeanalyzer.config.AppProperties;
import br.ufsm.codeanalyzer.config.AsyncConfig;
import br.ufsm.codeanalyzer.entrada.EntradaProjeto;
import br.ufsm.codeanalyzer.execucao.Arquivos;
import br.ufsm.codeanalyzer.ia.ClienteIa;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Recebe as análises, coloca-as na fila de processamento e as mantém em memória por um tempo
 * limitado ({@code app.jobs.tempo-de-vida}) para consulta e download.
 */
@Service
public class GerenciadorAnalises {

    private static final Logger log = LoggerFactory.getLogger(GerenciadorAnalises.class);

    private final PipelineAnalise pipeline;
    private final ClienteIa ia;
    private final ThreadPoolTaskExecutor executor;
    private final AppProperties.Jobs config;
    private final Clock relogio;
    private final Path diretorioBase;
    private final Map<String, Analise> analises = new ConcurrentHashMap<>();
    private final Map<String, Future<?>> tarefas = new ConcurrentHashMap<>();

    public GerenciadorAnalises(PipelineAnalise pipeline, ClienteIa ia,
                               @Qualifier(AsyncConfig.EXECUTOR_ANALISES) ThreadPoolTaskExecutor executor,
                               AppProperties props, Clock relogio) {
        this.pipeline = pipeline;
        this.ia = ia;
        this.executor = executor;
        this.config = props.jobs();
        this.relogio = relogio;
        String configurado = config.diretorioTrabalho();
        this.diretorioBase = (configurado == null || configurado.isBlank()
                ? Path.of(System.getProperty("java.io.tmpdir"), "code-analyzer-workspace")
                : Path.of(configurado)).toAbsolutePath().normalize();
        try {
            Files.createDirectories(diretorioBase);
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível criar o diretório de trabalho " + diretorioBase, e);
        }
        apagarSobrasDeExecucoesAnteriores();
        log.info("Diretório de trabalho das análises: {}", diretorioBase);
    }

    /** Remove pastas de análises interrompidas (ex.: queda do servidor). Só toca em pastas com nome de UUID. */
    private void apagarSobrasDeExecucoesAnteriores() {
        try (Stream<Path> pastas = Files.list(diretorioBase)) {
            pastas.filter(Files::isDirectory)
                    .filter(p -> UUID_PASTA.matcher(p.getFileName().toString()).matches())
                    .forEach(Arquivos::apagar);
        } catch (IOException e) {
            log.warn("Não foi possível limpar {}: {}", diretorioBase, e.getMessage());
        }
    }

    private static final Pattern UUID_PASTA = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    /** Cria a análise e a coloca na fila. */
    public Analise iniciar(EntradaProjeto projeto, String origem) {
        if (!ia.configurado()) {
            throw new ServicoIndisponivelException("A IA não está configurada neste servidor. "
                    + "Defina IA_API_KEY no arquivo .env (ou use o Ollama, local e gratuito) e reinicie a aplicação.");
        }
        ia.problema().ifPresent(p -> {
            throw new ServicoIndisponivelException(p);
        });
        Analise analise = new Analise(projeto, origem, ia.descricao(), relogio);
        analises.put(analise.id(), analise);
        try {
            tarefas.put(analise.id(), executor.submit(() -> executar(analise)));
        } catch (TaskRejectedException e) {
            analises.remove(analise.id());
            throw new ServicoIndisponivelException("O servidor está com muitas análises na fila. Tente novamente em alguns minutos.");
        }
        log.info("Análise {} criada: {} ({} arquivo(s))", analise.id(), origem, analise.quantidadeArquivos());
        return analise;
    }

    private void executar(Analise analise) {
        Path diretorio = diretorioBase.resolve(analise.id());
        try {
            if (analise.cancelamentoSolicitado()) {
                analise.marcarCancelada();
                return;
            }
            pipeline.processar(analise, diretorio);
            log.info("Análise {} terminou: {}", analise.id(), analise.status());
        } finally {
            tarefas.remove(analise.id());
            Arquivos.apagar(diretorio);
        }
    }

    public Optional<Analise> buscar(String id) {
        return Optional.ofNullable(id == null ? null : analises.get(id));
    }

    /** Pede o cancelamento; interrompe a thread para abortar chamadas à IA e processos em andamento. */
    public boolean cancelar(String id) {
        Analise analise = analises.get(id);
        if (analise == null || !analise.solicitarCancelamento()) {
            return false;
        }
        Future<?> tarefa = tarefas.get(id);
        if (tarefa != null) {
            tarefa.cancel(true);
        }
        return true;
    }

    /** Pasta onde cada execução cria seu diretório temporário. */
    public Path diretorioTrabalho() {
        return diretorioBase;
    }

    public int emAndamento() {
        return tarefas.size();
    }

    /** Remove da memória as análises encerradas há mais tempo que o tempo de vida configurado. */
    @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT5M")
    public void limparAntigas() {
        Instant limite = relogio.instant().minus(config.tempoDeVida());
        analises.values().removeIf(a -> a.status().terminal() && a.concluidaEm() != null && a.concluidaEm().isBefore(limite));
    }

    @PreDestroy
    public void encerrar() {
        analises.keySet().forEach(this::cancelar);
    }
}
