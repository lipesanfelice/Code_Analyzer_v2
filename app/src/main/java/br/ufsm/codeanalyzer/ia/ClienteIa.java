package br.ufsm.codeanalyzer.ia;

/**
 * Abstração do modelo de linguagem usado pela ferramenta. Permite trocar o provedor
 * (Groq, OpenAI, Gemini, Ollama...) sem alterar o restante do código.
 */
public interface ClienteIa {

    /**
     * Envia um par de mensagens (sistema + usuário) e devolve o texto gerado pelo modelo.
     *
     * @throws IaException se a IA não estiver configurada ou a chamada falhar
     */
    String completar(String promptSistema, String promptUsuario);

    /** Indica se há credenciais/endereço suficientes para chamar a IA. */
    boolean configurado();

    /** Descrição curta do provedor e modelo em uso (ex.: "groq / llama-3.3-70b-versatile"). */
    String descricao();
}
