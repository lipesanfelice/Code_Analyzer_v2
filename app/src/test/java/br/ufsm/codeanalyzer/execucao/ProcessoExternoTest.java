package br.ufsm.codeanalyzer.execucao;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class ProcessoExternoTest {

    @TempDir
    Path dir;

    @Test
    void processoNaoHerdaVariaveisDoServidor() throws Exception {
        assumeFalse(ProcessoExterno.windows());
        String vazada = System.getenv().keySet().stream()
                .filter(k -> !Set.of("PATH", "JAVA_HOME", "GOROOT", "HOME", "LANG", "TMPDIR").contains(k))
                .findFirst().orElse(null);
        ProcessoExterno.Saida s = ProcessoExterno.executar(List.of("env"), dir, Map.of("EXTRA", "1"), Duration.ofSeconds(10), 20_000);

        assertThat(s.ok()).isTrue();
        assertThat(s.texto()).contains("EXTRA=1").contains("HOME=" + dir.toAbsolutePath());
        if (vazada != null) {
            assertThat(s.texto()).doesNotContain(vazada + "=");
        }
    }

    @Test
    void tempoLimiteEncerraOProcesso() throws Exception {
        assumeFalse(ProcessoExterno.windows());
        long inicio = System.nanoTime();
        ProcessoExterno.Saida s = ProcessoExterno.executar(List.of("sleep", "30"), dir, Map.of(), Duration.ofMillis(500), 1000);

        assertThat(s.tempoEsgotado()).isTrue();
        assertThat(s.ok()).isFalse();
        assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(10));
    }

    @Test
    void saidaGrandeGuardaInicioEFim() throws Exception {
        assumeFalse(ProcessoExterno.windows());
        ProcessoExterno.Saida s = ProcessoExterno.executar(
                List.of("sh", "-c", "echo COMECO; yes linha | head -n 100000; echo FIM"), dir, Map.of(), Duration.ofSeconds(20), 2000);

        assertThat(s.texto()).startsWith("COMECO").contains("omitidos").endsWith("FIM\n");
        assertThat(s.texto().length()).isLessThan(2200);
    }

    @Test
    void entradaPadraoFechadaNaoTrava() throws Exception {
        assumeFalse(ProcessoExterno.windows());
        ProcessoExterno.Saida s = ProcessoExterno.executar(List.of("cat"), dir, Map.of(), Duration.ofSeconds(10), 1000);
        assertThat(s.ok()).isTrue();
    }

    @Test
    void arquivosNaoEscapamDoDiretorio() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> Arquivos.escrever(dir, "../fora.txt", "x"))
                .hasMessageContaining("fora do diretório");
    }
}
