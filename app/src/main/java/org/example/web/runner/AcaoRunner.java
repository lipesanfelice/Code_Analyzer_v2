package org.example.web.runner;

import org.example.web.service.GeradorTestesService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class AcaoRunner implements CommandLineRunner {

    private final GeradorTestesService geradorTestesService;

    public AcaoRunner(GeradorTestesService geradorTestesService) {
        this.geradorTestesService = geradorTestesService;
    }

    @Override
    public void run(String... args) throws Exception {
        // Exemplo de execução via runner/CLI utilizando o serviço atualizado
        String relatorio = "";
        String codigoExemplo = "// Código para processar via runner";
        
        // Chamada atualizada para o método agnóstico de geração de testes
        String resultado = geradorTestesService.gerarTestesParaCodigo(codigoExemplo, "Java", relatorio);
        
        System.out.println("Runner executado com sucesso.");
    }
}