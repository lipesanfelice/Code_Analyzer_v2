package org.example.web.service;

import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@SuppressWarnings({"null", "unchecked"})
@Service
public class SseNotificationService {

    // Guarda as conexões abertas por ID de processamento
    private final Map<String, SseEmitter> emitters = new ConcurrentHashMap<>();

    /**
     * Cria e registra um novo canal SSE para o ID do processamento.
     */
    public SseEmitter criarConexao(String processamentoId) {
        // Timeout de 10 minutos para a conexão SSE
        SseEmitter emitter = new SseEmitter(600_000L); 

        emitters.put(processamentoId, emitter);

        emitter.onCompletion(() -> emitters.remove(processamentoId));
        emitter.onTimeout(() -> emitters.remove(processamentoId));
        emitter.onError((e) -> emitters.remove(processamentoId));

        return emitter;
    }

    /**
     * Envia uma atualização de progresso para o cliente conectado.
     */
    public void enviarNotificacao(String processamentoId, String mensagem, Object dados) {
        SseEmitter emitter = emitters.get(processamentoId);
        if (emitter != null) {
            try {
                emitter.send(SseEmitter.event()
                        .name("progresso")
                        .data(Map.of("mensagem", mensagem, "payload", dados != null ? dados : "")));
            } catch (IOException e) {
                emitters.remove(processamentoId);
            }
        }
    }

    /**
     * Encerra a conexão SSE informando a conclusão do processo.
     */
    public void finalizarConexao(String processamentoId, Object resultadoFinal) {
        SseEmitter emitter = emitters.get(processamentoId);
        if (emitter != null) {
            try {
                emitter.send(SseEmitter.event()
                        .name("concluido")
                        .data(resultadoFinal));
                emitter.complete();
            } catch (IOException e) {
                emitter.completeWithError(e);
            } finally {
                emitters.remove(processamentoId);
            }
        }
    }
}