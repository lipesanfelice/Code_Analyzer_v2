package org.example.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

public class LeitorCodigo {

    private static final Map<String, String> MAPA_EXTENSOES = new HashMap<>();

    static {
        // Mapeamento de extensões para linguagens comuns
        MAPA_EXTENSOES.put("java", "Java");
        MAPA_EXTENSOES.put("py", "Python");
        MAPA_EXTENSOES.put("js", "JavaScript");
        MAPA_EXTENSOES.put("ts", "TypeScript");
        MAPA_EXTENSOES.put("jsx", "JavaScript (React)");
        MAPA_EXTENSOES.put("tsx", "TypeScript (React)");
        MAPA_EXTENSOES.put("go", "Go");
        MAPA_EXTENSOES.put("rs", "Rust");
        MAPA_EXTENSOES.put("cpp", "C++");
        MAPA_EXTENSOES.put("c", "C");
        MAPA_EXTENSOES.put("cs", "C#");
        MAPA_EXTENSOES.put("php", "PHP");
        MAPA_EXTENSOES.put("rb", "Ruby");
        MAPA_EXTENSOES.put("kt", "Kotlin");
    }

    /**
     * Lê o conteúdo de um arquivo de texto/código fonte no caminho especificado.
     */
    public static String lerArquivo(String caminhoArquivo) {
        try {
            Path path = Paths.get(caminhoArquivo);
            return Files.readString(path);
        } catch (IOException e) {
            throw new RuntimeException("Erro ao ler o arquivo de código fonte: " + caminhoArquivo, e);
        }
    }

    /**
     * Detecta o nome amigável da linguagem com base no caminho/extensão do arquivo.
     */
    public static String detectarLinguagem(String caminhoArquivo) {
        String extensao = obterExtensao(caminhoArquivo);
        return MAPA_EXTENSOES.getOrDefault(extensao.toLowerCase(), "Desconhecida/Texto");
    }

    /**
     * Extrai a extensão do arquivo (ex: "java", "py", "js").
     */
    public static String obterExtensao(String caminhoArquivo) {
        if (caminhoArquivo == null || !caminhoArquivo.contains(".")) {
            return "";
        }
        return caminhoArquivo.substring(caminhoArquivo.lastIndexOf(".") + 1);
    }
}