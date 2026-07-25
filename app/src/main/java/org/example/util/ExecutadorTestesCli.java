package org.example.util;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

public class ExecutadorTestesCli {

    public static class ResultadoExecucao {
        private final boolean sucesso;
        private final String saidaTerminal; // Corrigido: 's' minúsculo para bater com o parâmetro e o getter

        public ResultadoExecucao(boolean sucesso, String saidaTerminal) {
            this.sucesso = sucesso;
            this.saidaTerminal = saidaTerminal;
        }

        public boolean isSucesso() { 
            return sucesso; 
        }

        public String getSaidaTerminal() { 
            return saidaTerminal; 
        }
    }

    /**
     * Executa os testes unitários no ambiente local de acordo com a linguagem.
     */
    public static ResultadoExecucao executarTestes(String diretorioProjeto, String linguagem) {
        String comando = obterComandoTeste(linguagem);
        if (comando == null) {
            return new ResultadoExecucao(false, "Linguagem sem suporte a execução automática configurado.");
        }

        StringBuilder output = new StringBuilder();
        try {
            ProcessBuilder pb;
            boolean isWindows = System.getProperty("os.name").toLowerCase().contains("win");

            if (isWindows) {
                pb = new ProcessBuilder("cmd.exe", "/c", comando);
            } else {
                pb = new ProcessBuilder("sh", "-c", comando);
            }

            pb.directory(new File(diretorioProjeto));
            pb.redirectErrorStream(true);

            Process process = pb.start();

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            // Timeout de segurança de 60 segundos por suite de testes
            boolean executouSemTimeout = process.waitFor(60, TimeUnit.SECONDS);

            if (!executouSemTimeout) {
                process.destroyForcibly();
                return new ResultadoExecucao(false, "Timeout: A execução dos testes excedeu 60 segundos.");
            }

            boolean sucesso = (process.exitValue() == 0);
            return new ResultadoExecucao(sucesso, output.toString());

        } catch (Exception e) {
            return new ResultadoExecucao(false, "Erro ao executar comando no SO: " + e.getMessage() + "\n" + output);
        }
    }

    private static String obterComandoTeste(String linguagem) {
        return switch (linguagem.toLowerCase()) {
            case "java" -> "./gradlew test";
            case "python" -> "pytest";
            case "javascript", "typescript" -> "npm test";
            case "go" -> "go test ./...";
            default -> null;
        };
    }
}