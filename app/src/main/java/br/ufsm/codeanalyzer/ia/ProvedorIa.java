package br.ufsm.codeanalyzer.ia;

import java.util.Arrays;
import java.util.Optional;

/**
 * Provedores pré-configurados. Todos expõem uma API compatível com o endpoint
 * {@code /chat/completions} da OpenAI; com o Ollama é usada a API nativa ({@code /api/chat}),
 * que permite definir o tamanho da janela de contexto.
 */
public enum ProvedorIa {

    GROQ("https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", true),
    OPENAI("https://api.openai.com/v1", "gpt-4.1-mini", true),
    GEMINI("https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash", true),
    OPENROUTER("https://openrouter.ai/api/v1", "meta-llama/llama-3.3-70b-instruct", true),
    /** Local e gratuito. Modelo padrão: qwen2.5-coder:7b (cerca de 4,7 GB; requer 8 GB de RAM). */
    OLLAMA("http://localhost:11434", "qwen2.5-coder:7b", false);

    private final String baseUrl;
    private final String modeloPadrao;
    private final boolean exigeChave;

    ProvedorIa(String baseUrl, String modeloPadrao, boolean exigeChave) {
        this.baseUrl = baseUrl;
        this.modeloPadrao = modeloPadrao;
        this.exigeChave = exigeChave;
    }

    public String baseUrl() {
        return baseUrl;
    }

    public String modeloPadrao() {
        return modeloPadrao;
    }

    public boolean exigeChave() {
        return exigeChave;
    }

    public static Optional<ProvedorIa> porNome(String nome) {
        if (nome == null) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(p -> p.name().equalsIgnoreCase(nome.trim())).findFirst();
    }
}
