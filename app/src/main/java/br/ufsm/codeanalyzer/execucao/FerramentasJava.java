package br.ufsm.codeanalyzer.execucao;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Disponibiliza em disco os JARs empacotados na aplicação (JUnit Console, agente JaCoCo e
 * Mockito), necessários para executar os testes Java gerados em um processo separado.
 */
@Component
public class FerramentasJava {

    private static final Logger log = LoggerFactory.getLogger(FerramentasJava.class);

    private volatile Ferramentas ferramentas;
    private volatile boolean falhou;

    /** Caminhos dos JARs extraídos. */
    public record Ferramentas(Path junitConsole, Path agenteJacoco, List<Path> bibliotecas, Path java) {
    }

    /** JDK com compilador disponível e JARs presentes. */
    public boolean disponivel() {
        return ToolProvider.getSystemJavaCompiler() != null && obter() != null;
    }

    /** Extrai os JARs na primeira chamada; devolve null se não estiverem empacotados. */
    public Ferramentas obter() {
        if (ferramentas == null && !falhou) {
            synchronized (this) {
                if (ferramentas == null && !falhou) {
                    try {
                        ferramentas = extrair();
                    } catch (IOException | UncheckedIOException e) {
                        falhou = true;
                        log.warn("Ferramentas de execução Java indisponíveis: {}", e.getMessage());
                    }
                }
            }
        }
        return ferramentas;
    }

    private Ferramentas extrair() throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(getClass().getClassLoader());
        Resource junit = resolver.getResource("classpath:ferramentas/junit-console.jar");
        Resource jacoco = resolver.getResource("classpath:ferramentas/jacocoagent.jar");
        if (!junit.exists() || !jacoco.exists()) {
            throw new IOException("JARs de ferramentas não encontrados no classpath (execute o build com o Gradle).");
        }
        Path destino = Files.createTempDirectory("code-analyzer-ferramentas-");
        Runtime.getRuntime().addShutdownHook(new Thread(() -> Arquivos.apagar(destino)));

        Path junitPath = copiar(junit, destino.resolve("junit-console.jar"));
        Path jacocoPath = copiar(jacoco, destino.resolve("jacocoagent.jar"));
        List<Path> libs = new ArrayList<>();
        Path dirLibs = Files.createDirectories(destino.resolve("lib"));
        for (Resource lib : resolver.getResources("classpath*:ferramentas/lib/*.jar")) {
            if (lib.getFilename() != null) {
                libs.add(copiar(lib, dirLibs.resolve(lib.getFilename())));
            }
        }
        Path java = Path.of(System.getProperty("java.home"), "bin", ProcessoExterno.windows() ? "java.exe" : "java");
        log.info("Ferramentas Java extraídas em {} ({} bibliotecas)", destino, libs.size());
        return new Ferramentas(junitPath, jacocoPath, List.copyOf(libs), java);
    }

    private static Path copiar(Resource recurso, Path alvo) throws IOException {
        try (InputStream in = recurso.getInputStream()) {
            Files.copy(in, alvo, StandardCopyOption.REPLACE_EXISTING);
        }
        return alvo;
    }
}
