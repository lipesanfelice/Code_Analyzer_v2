package br.ufsm.codeanalyzer.linguagem;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Linguagens reconhecidas pela ferramenta, com as extensões de arquivo e o framework
 * de testes que a IA deve usar em cada uma.
 */
public enum Linguagem {

    JAVA("Java", "java", List.of("java"),
            "JUnit 5 (org.junit.jupiter) e, se precisar isolar dependências, Mockito"),
    KOTLIN("Kotlin", "kotlin", List.of("kt"), "JUnit 5 com kotlin.test"),
    PYTHON("Python", "python", List.of("py"), "pytest"),
    JAVASCRIPT("JavaScript", "javascript", List.of("js", "mjs", "cjs", "jsx"),
            "o executor nativo do Node.js (módulos node:test e node:assert), sem dependências externas"),
    TYPESCRIPT("TypeScript", "typescript", List.of("ts", "tsx"), "Jest ou Vitest"),
    GO("Go", "go", List.of("go"), "o pacote nativo testing (sem bibliotecas externas)"),
    CSHARP("C#", "csharp", List.of("cs"), "xUnit"),
    PHP("PHP", "php", List.of("php"), "PHPUnit"),
    RUBY("Ruby", "ruby", List.of("rb"), "RSpec"),
    RUST("Rust", "rust", List.of("rs"), "o módulo de testes nativo (#[cfg(test)])"),
    C("C", "c", List.of("c", "h"), "Unity"),
    CPP("C++", "cpp", List.of("cpp", "cc", "cxx", "hpp"), "GoogleTest");

    private final String nome;
    private final String id;
    private final List<String> extensoes;
    private final String frameworkTeste;

    Linguagem(String nome, String id, List<String> extensoes, String frameworkTeste) {
        this.nome = nome;
        this.id = id;
        this.extensoes = extensoes;
        this.frameworkTeste = frameworkTeste;
    }

    /** Nome amigável (ex.: "Java"). */
    public String nome() {
        return nome;
    }

    /** Identificador estável usado na API e nos blocos de código Markdown (ex.: "java"). */
    public String id() {
        return id;
    }

    public List<String> extensoes() {
        return extensoes;
    }

    /** Extensão principal, sem ponto (ex.: "java"). */
    public String extensaoPadrao() {
        return extensoes.get(0);
    }

    public String frameworkTeste() {
        return frameworkTeste;
    }

    /** Detecta a linguagem pela extensão do nome do arquivo. */
    public static Optional<Linguagem> porNomeArquivo(String nomeArquivo) {
        if (nomeArquivo == null) {
            return Optional.empty();
        }
        int ponto = nomeArquivo.lastIndexOf('.');
        if (ponto < 0 || ponto == nomeArquivo.length() - 1) {
            return Optional.empty();
        }
        String ext = nomeArquivo.substring(ponto + 1).toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(l -> l.extensoes.contains(ext)).findFirst();
    }

    /** Converte o identificador recebido da interface (id ou nome, sem diferenciar maiúsculas). */
    public static Optional<Linguagem> porId(String valor) {
        if (valor == null || valor.isBlank()) {
            return Optional.empty();
        }
        String v = valor.trim();
        return Arrays.stream(values())
                .filter(l -> l.id.equalsIgnoreCase(v) || l.nome.equalsIgnoreCase(v) || l.name().equalsIgnoreCase(v))
                .findFirst();
    }
}
