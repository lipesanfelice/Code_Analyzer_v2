package br.ufsm.codeanalyzer.execucao;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Executa um comando externo com tempo limite, capturando a saída (stdout + stderr) com limite
 * de tamanho. A entrada padrão é fechada, para que programas que esperam teclado não travem.
 */
public final class ProcessoExterno {

    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase().contains("win");
    private static final File ENTRADA_VAZIA = new File(WINDOWS ? "NUL" : "/dev/null");

    private ProcessoExterno() {
    }

    /** Resultado de um comando. {@code codigoSaida} é -1 quando o tempo limite foi atingido. */
    public record Saida(int codigoSaida, String texto, boolean tempoEsgotado) {
        public boolean ok() {
            return !tempoEsgotado && codigoSaida == 0;
        }
    }

    public static Saida executar(List<String> comando, Path diretorio, Map<String, String> ambiente,
                                 Duration timeout, int maxCaracteres) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(comando)
                .directory(diretorio.toFile())
                .redirectErrorStream(true)
                .redirectInput(ProcessBuilder.Redirect.from(ENTRADA_VAZIA));
        Path temporario = Files.createDirectories(diretorio.resolve(".tmp"));
        prepararAmbiente(pb.environment(), diretorio, temporario);
        pb.environment().putAll(ambiente);
        Process processo = pb.start();

        LeitorLimitado leitor = new LeitorLimitado(processo.getInputStream(), maxCaracteres);
        Thread thread = Thread.ofVirtual().start(leitor);
        try {
            boolean terminou = processo.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!terminou) {
                processo.descendants().forEach(ProcessHandle::destroyForcibly);
                processo.destroyForcibly();
                processo.waitFor(5, TimeUnit.SECONDS);
            }
            thread.join(Duration.ofSeconds(5));
            return new Saida(terminou ? processo.exitValue() : -1, leitor.texto(), !terminou);
        } catch (InterruptedException e) {
            processo.descendants().forEach(ProcessHandle::destroyForcibly);
            processo.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Execução interrompida", e);
        }
    }

    /**
     * O processo filho NÃO herda as variáveis do servidor: o código enviado pelo usuário seria capaz
     * de ler segredos como a chave da IA. Apenas o mínimo necessário para as ferramentas é mantido.
     */
    static void prepararAmbiente(Map<String, String> env, Path diretorio, Path temporario) {
        Map<String, String> original = Map.copyOf(env);
        env.clear();
        for (String nome : VARIAVEIS_PRESERVADAS) {
            String valor = original.get(nome);
            if (valor == null && WINDOWS) {
                valor = original.entrySet().stream()
                        .filter(e -> e.getKey().equalsIgnoreCase(nome))
                        .map(Map.Entry::getValue).findFirst().orElse(null);
            }
            if (valor != null) {
                env.put(nome, valor);
            }
        }
        String dir = diretorio.toAbsolutePath().toString();
        String tmp = temporario.toAbsolutePath().toString();
        env.put("HOME", dir);
        env.put("TMPDIR", tmp);
        if (WINDOWS) {
            env.put("USERPROFILE", dir);
            env.put("TEMP", tmp);
            env.put("TMP", tmp);
        } else {
            env.put("LANG", "C.UTF-8");
        }
        env.put("NO_COLOR", "1");
        env.put("PYTHONDONTWRITEBYTECODE", "1");
        env.put("PYTHONIOENCODING", "utf-8");
    }

    private static final List<String> VARIAVEIS_PRESERVADAS = List.of(
            "PATH", "SystemRoot", "windir", "ComSpec", "PATHEXT", "JAVA_HOME", "GOROOT");

    /** Verifica se um comando existe executando-o com argumentos inofensivos (ex.: --version). */
    public static boolean comandoDisponivel(List<String> comando, Path diretorio) {
        try {
            return executar(comando, diretorio, Map.of(), Duration.ofSeconds(20), 2000).ok();
        } catch (IOException e) {
            return false;
        }
    }

    public static boolean windows() {
        return WINDOWS;
    }

    /** Consome o stream até o fim (para o processo não bloquear), guardando só o início e o fim. */
    private static final class LeitorLimitado implements Runnable {
        private final InputStream in;
        private final int max;
        private final ByteArrayOutputStream inicio = new ByteArrayOutputStream();
        private final byte[] fim;
        private int posFim;
        private boolean circulou;
        private long total;

        LeitorLimitado(InputStream in, int maxCaracteres) {
            this.in = in;
            this.max = Math.max(1000, maxCaracteres);
            this.fim = new byte[this.max / 2];
        }

        @Override
        public void run() {
            byte[] buffer = new byte[8192];
            try (in) {
                int lidos;
                while ((lidos = in.read(buffer)) != -1) {
                    synchronized (this) {
                        for (int i = 0; i < lidos; i++) {
                            guardar(buffer[i]);
                        }
                    }
                }
            } catch (IOException ignorado) {
                // processo encerrado
            }
        }

        private void guardar(byte b) {
            total++;
            if (inicio.size() < max / 2) {
                inicio.write(b);
                return;
            }
            fim[posFim] = b;
            posFim = (posFim + 1) % fim.length;
            if (posFim == 0) {
                circulou = true;
            }
        }

        synchronized String texto() {
            String comeco = inicio.toString(StandardCharsets.UTF_8);
            byte[] ordem;
            if (circulou) {
                ordem = new byte[fim.length];
                System.arraycopy(fim, posFim, ordem, 0, fim.length - posFim);
                System.arraycopy(fim, 0, ordem, fim.length - posFim, posFim);
            } else {
                ordem = Arrays.copyOf(fim, posFim);
            }
            String ultimos = new String(ordem, StandardCharsets.UTF_8);
            long omitidos = total - inicio.size() - ordem.length;
            return omitidos > 0
                    ? comeco + "\n… (" + omitidos + " bytes de saída omitidos) …\n" + ultimos
                    : comeco + ultimos;
        }
    }
}
