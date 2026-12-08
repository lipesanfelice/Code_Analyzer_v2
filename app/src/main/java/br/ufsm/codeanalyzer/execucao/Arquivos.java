package br.ufsm.codeanalyzer.execucao;

import br.ufsm.codeanalyzer.entrada.ArquivoFonte;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/** Operações de arquivo usadas pelos executores, sempre confinadas ao diretório da execução. */
public final class Arquivos {

    private Arquivos() {
    }

    /**
     * Grava {@code conteudo} em {@code raiz/relativo}, criando as pastas necessárias.
     *
     * @throws IOException se o caminho resultante sair de {@code raiz}
     */
    public static Path escrever(Path raiz, String relativo, String conteudo) throws IOException {
        Path base = raiz.toAbsolutePath().normalize();
        Path destino = base.resolve(relativo).normalize();
        if (!destino.startsWith(base) || destino.equals(base)) {
            throw new IOException("Caminho fora do diretório de trabalho: " + relativo);
        }
        Files.createDirectories(destino.getParent());
        Files.writeString(destino, conteudo, StandardCharsets.UTF_8);
        return destino;
    }

    /** Grava todos os arquivos de uma linguagem preservando a estrutura de pastas enviada. */
    public static void escreverFontes(Path raiz, Iterable<ArquivoFonte> fontes) throws IOException {
        for (ArquivoFonte f : fontes) {
            escrever(raiz, f.caminho(), f.conteudo());
        }
    }

    /** Caminho relativo do arquivo de teste: mesma pasta do arquivo testado. */
    public static String irmao(ArquivoFonte alvo, String nomeArquivo) {
        return alvo.diretorio().isEmpty() ? nomeArquivo : alvo.diretorio() + "/" + nomeArquivo;
    }

    /** Apaga um diretório recursivamente (melhor esforço). */
    public static void apagar(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> arquivos = Files.walk(dir)) {
            arquivos.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignorado) {
                    // melhor esforço
                }
            });
        } catch (IOException ignorado) {
            // melhor esforço
        }
    }
}
