package org.example.web.controller;

import java.util.UUID;
import org.example.web.dto.ProcessamentoRequest;
import org.example.web.service.ProcessamentoService;
import org.example.web.service.SseNotificationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/processamento")
public class ProcessamentoController {

    private final ProcessamentoService processamentoService;
    private final SseNotificationService sseNotificationService;

    public ProcessamentoController(ProcessamentoService processamentoService, SseNotificationService sseNotificationService) {
        this.processamentoService = processamentoService;
        this.sseNotificationService = sseNotificationService;
    }

    /**
     * Dispara o processamento assíncrono e devolve um ID instantaneamente.
     */
    @PostMapping("/iniciar")
    public ResponseEntity<String> iniciarProcessamento(@RequestBody ProcessamentoRequest request) {
        String processamentoId = UUID.randomUUID().toString();
        
        // Executa em segundo plano sem travar a resposta HTTP
        processamentoService.processarAnaliseAssincrona(processamentoId, request);

        // Retorna o ID imediatamente ao cliente
        return ResponseEntity.ok(processamentoId);
    }

    /**
     * O frontend se conecta nesta URL via EventSource para receber notificações em tempo real.
     */
    @GetMapping(value = "/stream/{id}", produces = "text/event-stream")
    public SseEmitter conectarStream(@PathVariable("id") String id) {
        return sseNotificationService.criarConexao(id);
    }
}