package br.ufsm.codeanalyzer.web;

import br.ufsm.codeanalyzer.analise.Analise;
import br.ufsm.codeanalyzer.analise.Evento;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Uma conexão SSE com o navegador. Os eventos da análise são colocados em uma fila (sem bloquear
 * o processamento) e enviados por uma thread virtual própria, que também envia um "ping" periódico
 * para manter a conexão aberta em proxies.
 */
final class ConexaoSse implements Consumer<Evento> {

    static final Duration INTERVALO_PING = Duration.ofSeconds(15);

    private final Analise analise;
    private final SseEmitter emitter = new SseEmitter(0L);
    private final BlockingQueue<Evento> fila = new LinkedBlockingQueue<>();
    private volatile boolean ativa = true;

    private ConexaoSse(Analise analise) {
        this.analise = analise;
        emitter.onCompletion(this::encerrar);
        emitter.onTimeout(this::encerrar);
        emitter.onError(e -> encerrar());
    }

    /** Abre a conexão reenviando os eventos posteriores a {@code ultimoId} (reconexão automática do navegador). */
    static SseEmitter abrir(Analise analise, long ultimoId) {
        ConexaoSse conexao = new ConexaoSse(analise);
        List<Evento> anteriores = analise.inscrever(conexao, ultimoId);
        conexao.fila.addAll(anteriores);
        Thread.ofVirtual().name("sse-" + analise.id()).start(conexao::enviar);
        return conexao.emitter;
    }

    @Override
    public void accept(Evento evento) {
        if (ativa) {
            fila.offer(evento);
        }
    }

    private void enviar() {
        try {
            emitter.send(SseEmitter.event().reconnectTime(3000).comment("conectado"));
            while (ativa) {
                // O evento FIM é enfileirado junto com a mudança para o status terminal; se a fila está
                // vazia e a análise já terminou, o cliente já recebeu tudo (reconexão após o fim).
                if (fila.isEmpty() && analise.status().terminal()) {
                    emitter.complete();
                    break;
                }
                Evento e = fila.poll(INTERVALO_PING.toMillis(), TimeUnit.MILLISECONDS);
                if (e == null) {
                    emitter.send(SseEmitter.event().comment("ping"));
                    continue;
                }
                emitter.send(SseEmitter.event()
                        .id(Long.toString(e.id()))
                        .name(e.tipo().name().toLowerCase(Locale.ROOT))
                        .data(e, MediaType.APPLICATION_JSON));
                if (e.tipo() == Evento.Tipo.FIM) {
                    emitter.complete();
                    break;
                }
            }
        } catch (IOException | IllegalStateException e) {
            // navegador desconectou
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            encerrar();
        }
    }

    private void encerrar() {
        ativa = false;
        analise.cancelarInscricao(this);
    }
}
