package br.ufsm.codeanalyzer.entrada;

import br.ufsm.codeanalyzer.config.AppProperties;
import br.ufsm.codeanalyzer.linguagem.Linguagem;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Converte o que o usuário enviou (código colado, arquivo único ou projeto .zip) em
 * {@link ArquivoFonte}s validados.
 *
 * <p>Proteções aplicadas: limite de tamanho por arquivo e do total descompactado (zip bomb),
 * caminhos com ".." ou absolutos são descartados (zip slip), pastas de dependências/build e
 * arquivos de teste já existentes são ignorados.</p>
 */
@Component
public class LeitorEntrada {

    /** Limite de arquivos de código lidos de um .zip (contexto + alvos). */
    static final int MAX_FONTES_PROJETO = 400;

    private static final Set<String> PASTAS_IGNORADAS = Set.of(
            "node_modules", "build", "target", "dist", "out", "bin", "obj", "venv", "env",
            "__pycache__", "vendor", "__macosx", "coverage", "gradle");

    private static final Pattern CLASSE_PUBLICA_JAVA = Pattern.compile(
            "\\bpublic\\s+(?:(?:final|abstract|sealed|non-sealed|static)\\s+)*(?:class|interface|enum|record)\\s+([A-Za-z_$][\\w$]*)");
    private static final Pattern CLASSE_JAVA = Pattern.compile(
            "\\b(?:class|interface|enum|record)\\s+([A-Za-z_$][\\w$]*)");
    private static final Pattern NOME_SEGURO = Pattern.compile("[^\\w.\\-]");

    private final AppProperties.Entrada limites;

    public LeitorEntrada(AppProperties props) {
        this.limites = props.entrada();
    }

    /** Código colado no editor da interface. */
    public EntradaProjeto deCodigoColado(String codigo, Linguagem linguagem, String nomeSugerido) {
        if (codigo == null || codigo.isBlank()) {
            throw new EntradaInvalidaException("Cole algum código antes de enviar.");
        }
        if (linguagem == null) {
            throw new EntradaInvalidaException("Selecione a linguagem do código.");
        }
        if (codigo.getBytes(StandardCharsets.UTF_8).length > limites.maxBytesPorArquivo()) {
            throw new EntradaInvalidaException("O código excede o limite de " + kb(limites.maxBytesPorArquivo()) + ".");
        }
        String nome = nomeParaCodigoColado(codigo, linguagem, nomeSugerido);
        ArquivoFonte arquivo = new ArquivoFonte(nome, linguagem, normalizarQuebras(codigo));
        return new EntradaProjeto(List.of(arquivo), List.of(arquivo), List.of());
    }

    /** Arquivo enviado: um arquivo de código ou um projeto compactado (.zip). */
    public EntradaProjeto deArquivo(String nomeOriginal, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new EntradaInvalidaException("O arquivo enviado está vazio.");
        }
        String nome = sanitizarNome(nomeOriginal == null ? "" : nomeOriginal);
        if (nome.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            return deZip(bytes);
        }
        Linguagem linguagem = Linguagem.porNomeArquivo(nome).orElseThrow(() -> new EntradaInvalidaException(
                "Extensão de arquivo não suportada: \"" + nome + "\". Envie um arquivo de código ou um .zip."));
        if (bytes.length > limites.maxBytesPorArquivo()) {
            throw new EntradaInvalidaException("O arquivo excede o limite de " + kb(limites.maxBytesPorArquivo()) + ".");
        }
        String conteudo = decodificar(bytes)
                .orElseThrow(() -> new EntradaInvalidaException("O arquivo não parece ser texto."));
        ArquivoFonte arquivo = new ArquivoFonte(nome, linguagem, conteudo);
        return new EntradaProjeto(List.of(arquivo), List.of(arquivo), List.of());
    }

    private EntradaProjeto deZip(byte[] bytes) {
        Map<String, ArquivoFonte> fontes = new LinkedHashMap<>();
        List<String> ignorados = new ArrayList<>();
        long totalDescompactado = 0;
        boolean algumaEntrada = false;

        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8)) {
            ZipEntry entrada;
            while ((entrada = zip.getNextEntry()) != null) {
                algumaEntrada = true;
                if (entrada.isDirectory()) {
                    continue;
                }
                Optional<String> caminho = normalizarCaminho(entrada.getName());
                if (caminho.isEmpty()) {
                    ignorados.add(entrada.getName() + " (caminho inválido)");
                    continue;
                }
                String c = caminho.get();
                if (deveIgnorarCaminho(c)) {
                    continue;
                }
                Optional<Linguagem> linguagem = Linguagem.porNomeArquivo(c);
                if (linguagem.isEmpty()) {
                    continue;
                }
                if (ehArquivoDeTeste(c)) {
                    ignorados.add(c + " (arquivo de teste existente)");
                    continue;
                }
                if (fontes.size() >= MAX_FONTES_PROJETO) {
                    ignorados.add(c + " (limite de " + MAX_FONTES_PROJETO + " arquivos de código)");
                    continue;
                }
                byte[] conteudo = lerComLimite(zip, limites.maxBytesPorArquivo());
                if (conteudo == null) {
                    ignorados.add(c + " (maior que " + kb(limites.maxBytesPorArquivo()) + ")");
                    totalDescompactado += limites.maxBytesPorArquivo();
                } else {
                    totalDescompactado += conteudo.length;
                    decodificar(conteudo).ifPresentOrElse(
                            texto -> fontes.put(c, new ArquivoFonte(c, linguagem.get(), texto)),
                            () -> ignorados.add(c + " (não é texto)"));
                }
                if (totalDescompactado > limites.maxBytesDescompactados()) {
                    throw new EntradaInvalidaException("O conteúdo descompactado do .zip excede o limite de "
                            + kb(limites.maxBytesDescompactados()) + ".");
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            throw new EntradaInvalidaException("Não foi possível ler o arquivo .zip: " + e.getMessage());
        }

        if (!algumaEntrada) {
            throw new EntradaInvalidaException("O arquivo .zip está vazio ou corrompido.");
        }
        if (fontes.isEmpty()) {
            throw new EntradaInvalidaException("Nenhum arquivo de código suportado foi encontrado no .zip.");
        }

        List<ArquivoFonte> ordenados = fontes.values().stream()
                .sorted(Comparator.comparing(ArquivoFonte::caminho))
                .toList();
        List<ArquivoFonte> alvos = ordenados.stream().filter(f -> !f.conteudo().isBlank()).limit(limites.maxArquivos()).toList();
        ordenados.stream()
                .filter(f -> !alvos.contains(f))
                .forEach(f -> ignorados.add(f.caminho() + (f.conteudo().isBlank()
                        ? " (arquivo vazio)"
                        : " (limite de " + limites.maxArquivos() + " arquivos analisados por envio; usado apenas como contexto)")));
        return new EntradaProjeto(ordenados, alvos, ignorados);
    }

    // ------------------------------------------------------------------ auxiliares

    static Optional<String> normalizarCaminho(String nomeEntrada) {
        if (nomeEntrada == null || nomeEntrada.isBlank()) {
            return Optional.empty();
        }
        String c = nomeEntrada.replace('\\', '/');
        if (c.startsWith("/") || c.matches("^[A-Za-z]:.*")) {
            return Optional.empty();
        }
        List<String> partes = new ArrayList<>();
        for (String parte : c.split("/")) {
            if (parte.isEmpty() || parte.equals(".")) {
                continue;
            }
            if (parte.equals("..")) {
                return Optional.empty();
            }
            partes.add(parte);
        }
        return partes.isEmpty() ? Optional.empty() : Optional.of(String.join("/", partes));
    }

    private static boolean deveIgnorarCaminho(String caminho) {
        for (String parte : caminho.split("/")) {
            if (parte.startsWith(".") || PASTAS_IGNORADAS.contains(parte.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    static boolean ehArquivoDeTeste(String caminho) {
        String c = caminho.toLowerCase(Locale.ROOT);
        String nomeOriginal = caminho.substring(caminho.lastIndexOf('/') + 1);
        String nome = c.substring(c.lastIndexOf('/') + 1);
        return c.contains("/src/test/") || c.startsWith("src/test/")
                || c.contains("/__tests__/") || c.startsWith("__tests__/")
                || c.startsWith("tests/") || c.contains("/tests/")
                || nomeOriginal.matches(".*Tests?\\.(java|kt|cs)$")
                || nome.matches("test_.*\\.py$") || nome.matches(".*_test\\.(py|go)$")
                || nome.matches(".*\\.(test|spec)\\.[cm]?[jt]sx?$");
    }

    private static byte[] lerComLimite(InputStream in, long limite) throws IOException {
        ByteArrayOutputStream saida = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long total = 0;
        int lidos;
        while ((lidos = in.read(buffer)) != -1) {
            total += lidos;
            if (total > limite) {
                return null;
            }
            saida.write(buffer, 0, lidos);
        }
        return saida.toByteArray();
    }

    /** Decodifica como UTF-8; se inválido, tenta ISO-8859-1 (comum em arquivos salvos no Windows). */
    static Optional<String> decodificar(byte[] bytes) {
        for (byte b : bytes) {
            if (b == 0) {
                return Optional.empty(); // binário
            }
        }
        String texto;
        try {
            texto = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            texto = new String(bytes, StandardCharsets.ISO_8859_1);
        }
        if (texto.startsWith("﻿")) {
            texto = texto.substring(1);
        }
        return Optional.of(normalizarQuebras(texto));
    }

    private static String normalizarQuebras(String texto) {
        return texto.replace("\r\n", "\n").replace('\r', '\n');
    }

    static String sanitizarNome(String nome) {
        String base = nome.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        base = NOME_SEGURO.matcher(base).replaceAll("_");
        while (base.startsWith(".")) {
            base = base.substring(1);
        }
        return base.isBlank() ? "arquivo" : base;
    }

    private static String nomeParaCodigoColado(String codigo, Linguagem linguagem, String nomeSugerido) {
        if (nomeSugerido != null && !nomeSugerido.isBlank()) {
            String nome = sanitizarNome(nomeSugerido.trim());
            if (Linguagem.porNomeArquivo(nome).filter(l -> l == linguagem).isPresent()) {
                return nome;
            }
        }
        if (linguagem == Linguagem.JAVA) {
            Matcher publica = CLASSE_PUBLICA_JAVA.matcher(codigo);
            if (publica.find()) {
                return publica.group(1) + ".java";
            }
            Matcher qualquer = CLASSE_JAVA.matcher(codigo);
            if (qualquer.find()) {
                return qualquer.group(1) + ".java";
            }
            return "CodigoUsuario.java";
        }
        if (linguagem == Linguagem.KOTLIN) {
            Matcher classe = CLASSE_JAVA.matcher(codigo);
            return (classe.find() ? classe.group(1) : "CodigoUsuario") + ".kt";
        }
        return "codigo." + linguagem.extensaoPadrao();
    }

    private static String kb(long bytes) {
        return bytes >= 1_000_000 ? (bytes / 1_000_000) + " MB" : (bytes / 1000) + " KB";
    }
}
