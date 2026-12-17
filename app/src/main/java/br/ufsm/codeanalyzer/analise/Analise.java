package br.ufsm.codeanalyzer.analise;

import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.entrada.EntradaProjeto;
import br.ufsm.codeanalyzer.execucao.ResultadoExecucao;
import br.ufsm.codeanalyzer.execucao.Situacao;
import br.ufsm.codeanalyzer.metricas.CalculadoraMetricas;
import br.ufsm.codeanalyzer.metricas.MetricasCodigo;
import br.ufsm.codeanalyzer.metricas.MetricasTestes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Estado de uma análise em andamento. É alterada pela thread que processa a análise e lida
 * pelas requisições HTTP; todo acesso ao estado é sincronizado no próprio objeto.
 */
public class Analise {

    private static final Logger LOG = LoggerFactory.getLogger(Analise.class);

    private final String id = UUID.randomUUID().toString();
    private final Clock relogio;
    private final EntradaProjeto projeto;
    private final String origem;
    private final String modeloIa;
    private final Instant criadaEm;
    private final List<EstadoArquivo> arquivos;
    private final List<Evento> eventos = new ArrayList<>();
    private final List<Consumer<Evento>> ouvintes = new CopyOnWriteArrayList<>();

    private StatusAnalise status = StatusAnalise.NA_FILA;
    private Instant iniciadaEm;
    private Instant concluidaEm;
    private String erro;
    private volatile boolean cancelamentoSolicitado;
    private final AtomicBoolean execucaoManual = new AtomicBoolean();

    public Analise(EntradaProjeto projeto, String origem, String modeloIa, Clock relogio) {
        this.projeto = projeto;
        this.origem = origem;
        this.modeloIa = modeloIa;
        this.relogio = relogio;
        this.criadaEm = relogio.instant();
        this.arquivos = projeto.alvos().stream().map(EstadoArquivo::new).toList();
        registrar(Evento.Tipo.STATUS, "Análise na fila (" + arquivos.size() + " arquivo(s)).", null);
    }

    public String id() {
        return id;
    }

    public EntradaProjeto projeto() {
        return projeto;
    }

    public int quantidadeArquivos() {
        return arquivos.size();
    }

    public ArquivoFonte alvo(int indice) {
        return arquivos.get(indice).fonte;
    }

    public synchronized StatusAnalise status() {
        return status;
    }

    public synchronized Instant concluidaEm() {
        return concluidaEm;
    }

    public boolean cancelamentoSolicitado() {
        return cancelamentoSolicitado;
    }

    // ------------------------------------------------------------------ ciclo de vida

    public synchronized void iniciar() {
        if (status != StatusAnalise.NA_FILA) {
            return;
        }
        status = StatusAnalise.EM_ANDAMENTO;
        iniciadaEm = relogio.instant();
        registrar(Evento.Tipo.STATUS, "Análise iniciada.", null);
    }

    public synchronized void concluir() {
        long comErro = arquivos.stream().filter(a -> a.etapa == EtapaArquivo.ERRO).count();
        if (comErro == arquivos.size()) {
            falhar(arquivos.isEmpty() || arquivos.get(0).erro == null
                    ? "Nenhum arquivo pôde ser processado." : arquivos.get(0).erro);
            return;
        }
        finalizar(StatusAnalise.CONCLUIDA, null, comErro == 0
                ? "Análise concluída."
                : "Análise concluída com " + comErro + " arquivo(s) com erro.");
    }

    public synchronized void falhar(String motivo) {
        for (EstadoArquivo a : arquivos) {
            if (!a.etapa.finalizada()) {
                a.etapa = EtapaArquivo.ERRO;
                a.erro = a.erro != null ? a.erro : "Não processado: " + motivo;
            }
        }
        finalizar(StatusAnalise.FALHOU, motivo, "A análise falhou: " + motivo);
    }

    /** Marca o pedido de cancelamento; a thread de processamento o percebe entre as etapas. */
    public synchronized boolean solicitarCancelamento() {
        if (status.terminal()) {
            return false;
        }
        cancelamentoSolicitado = true;
        if (status == StatusAnalise.NA_FILA) {
            marcarCancelada();
        }
        return true;
    }

    public synchronized void marcarCancelada() {
        if (status.terminal()) {
            return;
        }
        for (EstadoArquivo a : arquivos) {
            if (!a.etapa.finalizada()) {
                a.etapa = EtapaArquivo.CANCELADO;
            }
        }
        finalizar(StatusAnalise.CANCELADA, null, "Análise cancelada.");
    }

    private void finalizar(StatusAnalise novo, String motivo, String mensagem) {
        if (status.terminal()) {
            return;
        }
        status = novo;
        erro = motivo;
        concluidaEm = relogio.instant();
        registrar(Evento.Tipo.FIM, mensagem, null);
    }

    // ------------------------------------------------------------------ arquivos

    public synchronized void etapa(int i, EtapaArquivo etapa, String mensagem) {
        arquivos.get(i).etapa = etapa;
        registrar(Evento.Tipo.ETAPA, mensagem, i);
    }

    public synchronized void definirAnalise(int i, String texto) {
        arquivos.get(i).analise = texto;
    }

    public synchronized void definirTeste(int i, String codigo, String nomeArquivo) {
        arquivos.get(i).codigoTeste = codigo;
        arquivos.get(i).nomeArquivoTeste = nomeArquivo;
    }

    public synchronized void registrarTentativa(int i, Tentativa tentativa) {
        arquivos.get(i).tentativas.add(tentativa);
        registrar(Evento.Tipo.TENTATIVA, "Tentativa " + tentativa.numero() + ": " + tentativa.resumo() + ".", i);
    }

    public synchronized void definirExecucao(int i, ResultadoExecucao resultado, String ferramenta) {
        arquivos.get(i).execucao = resultado;
        arquivos.get(i).ferramenta = ferramenta;
    }

    public synchronized void definirExplicacao(int i, String texto) {
        arquivos.get(i).explicacao = texto;
    }

    public synchronized void concluirArquivo(int i) {
        EstadoArquivo a = arquivos.get(i);
        a.etapa = EtapaArquivo.CONCLUIDO;
        String resumo = a.execucao == null ? "" : " — " + a.execucao.resumo();
        registrar(Evento.Tipo.ARQUIVO, a.fonte.caminho() + " concluído" + resumo + ".", i);
    }

    public synchronized void falharArquivo(int i, String motivo) {
        EstadoArquivo a = arquivos.get(i);
        a.etapa = EtapaArquivo.ERRO;
        a.erro = motivo;
        registrar(Evento.Tipo.ARQUIVO, a.fonte.caminho() + ": " + motivo, i);
    }

    // ------------------------------------------------------------------ execução manual (aba "Executar testes")

    /** Código do teste atual do arquivo (null se não foi gerado). */
    public synchronized String codigoTeste(int i) {
        return arquivos.get(i).codigoTeste;
    }

    /** Situação da execução automática do arquivo (null se não houve). */
    public synchronized Situacao situacaoExecucao(int i) {
        ResultadoExecucao r = arquivos.get(i).execucao;
        return r == null ? null : r.situacao();
    }

    /** Reserva a análise para uma execução manual; false se já houver uma em andamento. */
    public boolean iniciarExecucaoManual() {
        return execucaoManual.compareAndSet(false, true);
    }

    public void encerrarExecucaoManual() {
        execucaoManual.set(false);
    }

    public boolean execucaoManualEmAndamento() {
        return execucaoManual.get();
    }

    public synchronized void definirExecucaoManual(int i, ResultadoExecucao resultado, List<String> selecao) {
        arquivos.get(i).execucaoManual = new AnaliseDto.ExecucaoManual(relogio.instant(), List.copyOf(selecao),
                EstadoArquivo.dto(resultado));
    }

    // ------------------------------------------------------------------ eventos

    private void registrar(Evento.Tipo tipo, String mensagem, Integer arquivo) {
        Evento e = new Evento(eventos.size() + 1L, relogio.instant(), tipo, mensagem, arquivo, progresso());
        eventos.add(e);
        for (Consumer<Evento> ouvinte : ouvintes) {
            ouvinte.accept(e);
        }
    }

    /**
     * Inscreve um ouvinte e devolve, de forma atômica, os eventos já ocorridos após {@code ultimoId}.
     * O ouvinte é chamado com o lock da análise: ele não deve bloquear.
     */
    public synchronized List<Evento> inscrever(Consumer<Evento> ouvinte, long ultimoId) {
        ouvintes.add(ouvinte);
        return eventos.stream().filter(e -> e.id() > ultimoId).toList();
    }

    public void cancelarInscricao(Consumer<Evento> ouvinte) {
        ouvintes.remove(ouvinte);
    }

    public synchronized List<Evento> eventos() {
        return List.copyOf(eventos);
    }

    // ------------------------------------------------------------------ leitura

    private int progresso() {
        if (status.terminal()) {
            return 100;
        }
        if (arquivos.isEmpty() || status == StatusAnalise.NA_FILA) {
            return 0;
        }
        double soma = arquivos.stream().mapToDouble(a -> a.etapa.fracao()).sum();
        return (int) Math.min(99, Math.floor(soma * 100 / arquivos.size()));
    }

    public synchronized AnaliseDto paraDto() {
        List<AnaliseDto.Arquivo> lista = new ArrayList<>();
        for (int i = 0; i < arquivos.size(); i++) {
            lista.add(arquivos.get(i).paraDto(i));
        }
        return new AnaliseDto(id, status, progresso(), origem, modeloIa, criadaEm, iniciadaEm, concluidaEm, erro,
                projeto.ignorados(), execucaoManual.get(), lista);
    }

    /** Estado mutável de um arquivo; acessado apenas com o lock da análise. */
    private static final class EstadoArquivo {
        private final ArquivoFonte fonte;
        private final List<Tentativa> tentativas = new ArrayList<>();
        private EtapaArquivo etapa = EtapaArquivo.PENDENTE;
        private String analise;
        private String codigoTeste;
        private String nomeArquivoTeste;
        private String explicacao;
        private String ferramenta;
        private ResultadoExecucao execucao;
        private AnaliseDto.ExecucaoManual execucaoManual;
        private String erro;
        private final MetricasCodigo metricas;
        private String testeMedido;
        private MetricasTestes metricasTestes;

        EstadoArquivo(ArquivoFonte fonte) {
            this.fonte = fonte;
            this.metricas = medir(() -> CalculadoraMetricas.calcular(fonte.conteudo(), fonte.linguagem()));
        }

        /** As métricas são um extra: um erro no cálculo não pode derrubar a análise. */
        private <T> T medir(Supplier<T> calculo) {
            try {
                return calculo.get();
            } catch (RuntimeException e) {
                LOG.warn("Não foi possível calcular as métricas de {}: {}", fonte.caminho(), e.toString());
                return null;
            }
        }

        private MetricasTestes metricasTestes() {
            if (codigoTeste != null && !codigoTeste.equals(testeMedido)) {
                testeMedido = codigoTeste;
                metricasTestes = medir(() -> CalculadoraMetricas.calcularTestes(codigoTeste, fonte.linguagem()));
            }
            return codigoTeste == null ? null : metricasTestes;
        }

        static AnaliseDto.Execucao dto(ResultadoExecucao r) {
            return r == null ? null : new AnaliseDto.Execucao(r.situacao(), r.resumo(), r.saida(),
                    r.testesExecutados(), r.testesFalharam(), r.cobertura(), r.casos());
        }

        AnaliseDto.Arquivo paraDto(int indice) {
            return new AnaliseDto.Arquivo(indice, fonte.caminho(), fonte.linguagem().id(), fonte.linguagem().nome(),
                    etapa, fonte.conteudo(), analise, nomeArquivoTeste, codigoTeste, explicacao, ferramenta, dto(execucao),
                    execucaoManual, List.copyOf(tentativas), erro, metricas, metricasTestes());
        }
    }
}
