package org.example.web.controller;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.UUID;
import org.example.web.dto.ProcessamentoRequest;
import org.example.web.service.ProcessamentoService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/upload")
public class UploadController {

    private final ProcessamentoService processamentoService;

    public UploadController(ProcessamentoService processamentoService) {
        this.processamentoService = processamentoService;
    }

    /**
     * Upload de um trecho de código colado via texto no frontend.
     */
    @PostMapping("/codigo")
    public ResponseEntity<Map<String, String>> processarTrechoCodigo(@RequestBody Map<String, String> body) {
        String codigo = body.getOrDefault("codigo", "");
        String extensao = body.getOrDefault("extensao", "java"); // Padrão java se não informado
        
        try {
            // Cria um arquivo temporário para que a pipeline genérica consiga processar
            Path tempFile = Files.createTempFile("codigo_usuario_", "." + extensao);
            Files.writeString(tempFile, codigo);

            String processamentoId = UUID.randomUUID().toString();
            ProcessamentoRequest request = new ProcessamentoRequest();
            request.setPathArquivo(tempFile.toAbsolutePath().toString());

            processamentoService.processarAnaliseAssincrona(processamentoId, request);

            return ResponseEntity.ok(Map.of("processamentoId", processamentoId, "path", tempFile.toString()));
        } catch (IOException e) {
            return ResponseEntity.internalServerError().body(Map.of("erro", "Falha ao salvar trecho de código: " + e.getMessage()));
        }
    }

    /**
     * Upload de um único arquivo de código fonte (.py, .js, .java, etc).
     */
    @PostMapping("/arquivo")
    public ResponseEntity<Map<String, String>> processarArquivo(@RequestParam("file") MultipartFile file) {
        try {
            Path tempFile = Files.createTempFile("upload_", "_" + file.getOriginalFilename());
            file.transferTo(tempFile.toFile());

            String processamentoId = UUID.randomUUID().toString();
            ProcessamentoRequest request = new ProcessamentoRequest();
            request.setPathArquivo(tempFile.toAbsolutePath().toString());

            processamentoService.processarAnaliseAssincrona(processamentoId, request);

            return ResponseEntity.ok(Map.of("processamentoId", processamentoId, "path", tempFile.toString()));
        } catch (IOException e) {
            return ResponseEntity.internalServerError().body(Map.of("erro", "Falha no upload do arquivo: " + e.getMessage()));
        }
    }

    /**
     * Upload de projeto compactado (.zip).
     */
    @PostMapping("/zip")
    public ResponseEntity<Map<String, String>> processarProjetoZip(@RequestParam("file") MultipartFile file) {
        try {
            Path tempZip = Files.createTempFile("projeto_", ".zip");
            file.transferTo(tempZip.toFile());

            String processamentoId = UUID.randomUUID().toString();
            ProcessamentoRequest request = new ProcessamentoRequest();
            request.setPathArquivo(tempZip.toAbsolutePath().toString());

            processamentoService.processarAnaliseAssincrona(processamentoId, request);

            return ResponseEntity.ok(Map.of("processamentoId", processamentoId, "path", tempZip.toString()));
        } catch (IOException e) {
            return ResponseEntity.internalServerError().body(Map.of("erro", "Falha no upload do arquivo ZIP: " + e.getMessage()));
        }
    }
}