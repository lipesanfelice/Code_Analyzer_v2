// package org.example.web.ia;

// public interface ClienteIa {
//     Registro gerar(String prompt);
//     record Registro(String codigo, String explicacao) {}
// }

package org.example.web.ia;

public interface ClienteIa {
    /**
     * Envia um prompt simples para a IA e retorna a resposta em texto.
     */
    String enviarPrompt(String systemPrompt, String userPrompt);

    /**
     * Retorna o identificador do provedor atual (ex: "GROQ", "OPENAI", "GEMINI")
     */
    String getProvedorName();
}
