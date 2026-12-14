package br.ufsm.codeanalyzer.ia;

import br.ufsm.codeanalyzer.Configuracoes;
import br.ufsm.codeanalyzer.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClienteIaOpenAiCompativelTest {

    record Resposta(int status, String corpo) {
    }

    HttpServer servidor;
    final Deque<Resposta> respostas = new ArrayDeque<>();
    final List<JsonNode> recebidas = new ArrayList<>();
    final List<String> autorizacoes = new ArrayList<>();
    final ObjectMapper json = new ObjectMapper();
    /** Resposta do GET /api/tags do Ollama simulado (null: responde 500). */
    volatile String tags = "{\"models\":[]}";

    @BeforeEach
    void iniciar() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/chat/completions", troca -> {
            recebidas.add(json.readTree(troca.getRequestBody()));
            autorizacoes.add(troca.getRequestHeaders().getFirst("Authorization"));
            Resposta r = respostas.isEmpty() ? new Resposta(500, "sem resposta") : respostas.poll();
            byte[] corpo = r.corpo().getBytes(StandardCharsets.UTF_8);
            if (r.status() == 429) {
                troca.getResponseHeaders().add("Retry-After", "0");
            }
            troca.sendResponseHeaders(r.status(), corpo.length);
            troca.getResponseBody().write(corpo);
            troca.close();
        });
        // API nativa do Ollama
        servidor.createContext("/api/chat", troca -> {
            recebidas.add(json.readTree(troca.getRequestBody()));
            autorizacoes.add(troca.getRequestHeaders().getFirst("Authorization"));
            Resposta r = respostas.isEmpty() ? new Resposta(500, "sem resposta") : respostas.poll();
            responder(troca, r.status(), r.corpo());
        });
        servidor.createContext("/api/tags", troca -> responder(troca, tags == null ? 500 : 200, tags == null ? "erro" : tags));
        servidor.start();
    }

    private static void responder(com.sun.net.httpserver.HttpExchange troca, int status, String texto) throws IOException {
        byte[] corpo = texto.getBytes(StandardCharsets.UTF_8);
        troca.sendResponseHeaders(status, corpo.length);
        troca.getResponseBody().write(corpo);
        troca.close();
    }

    @AfterEach
    void parar() {
        servidor.stop(0);
    }

    ClienteIaOpenAiCompativel cliente(String provedor, String chave) {
        return cliente(provedor, chave, "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1/", "modelo-x");
    }

    ClienteIaOpenAiCompativel cliente(String provedor, String chave, String url, String modelo) {
        AppProperties base = Configuracoes.padrao();
        AppProperties props = new AppProperties(
                new AppProperties.Ia(provedor, url, chave, modelo, 0.3, Duration.ofSeconds(10), 3, true, 8192),
                base.execucao(), base.entrada(), base.jobs());
        return new ClienteIaOpenAiCompativel(props, json);
    }

    String raizOllama() {
        return "http://127.0.0.1:" + servidor.getAddress().getPort();
    }

    static String ok(String conteudo) {
        return "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":" + "\"" + conteudo + "\"}}]}";
    }

    @Test
    void enviaMensagensEDevolveOConteudo() {
        respostas.add(new Resposta(200, ok("olá")));

        assertThat(cliente("groq", "segredo").completar("sistema", "usuário")).isEqualTo("olá");
        JsonNode corpo = recebidas.get(0);
        assertThat(corpo.get("model").asText()).isEqualTo("modelo-x");
        assertThat(corpo.get("temperature").asDouble()).isEqualTo(0.3);
        assertThat(corpo.at("/messages/0/role").asText()).isEqualTo("system");
        assertThat(corpo.at("/messages/1/content").asText()).isEqualTo("usuário");
        assertThat(autorizacoes.get(0)).isEqualTo("Bearer segredo");
    }

    @Test
    void repeteEmLimiteDeRequisicoesEErroDoServidor() {
        respostas.add(new Resposta(429, "devagar"));
        respostas.add(new Resposta(503, "instável"));
        respostas.add(new Resposta(200, ok("enfim")));

        assertThat(cliente("groq", "k").completar("s", "u")).isEqualTo("enfim");
        assertThat(recebidas).hasSize(3);
    }

    @Test
    void chaveInvalidaEhFatalENaoRepete() {
        respostas.add(new Resposta(401, "{\"error\":\"invalid key\"}"));

        assertThatThrownBy(() -> cliente("groq", "k").completar("s", "u"))
                .isInstanceOfSatisfying(IaException.class, e -> {
                    assertThat(e.fatal()).isTrue();
                    assertThat(e.getMessage()).contains("401").contains("chave de API inválida");
                });
        assertThat(recebidas).hasSize(1);
    }

    @Test
    void respostaVaziaOuMalformada() {
        respostas.add(new Resposta(200, "{\"choices\":[]}"));
        respostas.add(new Resposta(200, "<html>"));
        ClienteIaOpenAiCompativel c = cliente("groq", "k");

        assertThatThrownBy(() -> c.completar("s", "u")).hasMessageContaining("vazia");
        assertThatThrownBy(() -> c.completar("s", "u")).hasMessageContaining("formato inesperado");
    }

    @Test
    void configuracao() {
        assertThat(cliente("groq", "").configurado()).isFalse();
        assertThatThrownBy(() -> cliente("groq", " ").completar("s", "u"))
                .isInstanceOfSatisfying(IaException.class, e -> assertThat(e.fatal()).isTrue());
        assertThat(cliente("ollama", "").configurado()).isTrue();     // local, sem chave
        assertThat(cliente("groq", "k").descricao()).isEqualTo("groq / modelo-x");
        assertThat(cliente("groq", "k").problema()).isEmpty();          // só o Ollama é verificado
    }

    @Test
    void semProvedorDefinidoUsaOllamaOuGroqSeHouverChave() {
        assertThat(cliente("", "", null, null).descricao()).isEqualTo("ollama / qwen2.5-coder:7b");
        assertThat(cliente(null, "k", null, null).descricao()).isEqualTo("groq / llama-3.3-70b-versatile");
        assertThat(cliente("", "k", "http://meu-servidor/v1", "m").descricao()).isEqualTo("personalizado / m");
    }

    @Test
    void ollamaUsaApiNativaComJanelaDeContexto() {
        respostas.add(new Resposta(200, "{\"model\":\"modelo-x\",\"message\":{\"role\":\"assistant\",\"content\":\"oi\"},\"done\":true}"));

        // aceita o endereço no formato OpenAI (".../v1") e usa a raiz
        assertThat(cliente("ollama", "", raizOllama() + "/v1", "modelo-x").completar("sistema", "usuário")).isEqualTo("oi");
        JsonNode corpo = recebidas.get(0);
        assertThat(corpo.get("stream").asBoolean()).isFalse();
        assertThat(corpo.at("/options/num_ctx").asInt()).isEqualTo(8192);
        assertThat(corpo.at("/options/temperature").asDouble()).isEqualTo(0.3);
        assertThat(corpo.at("/messages/1/content").asText()).isEqualTo("usuário");
        assertThat(autorizacoes.get(0)).isNull();
    }

    @Test
    void ollamaComModeloNaoBaixadoEhFatalComInstrucao() {
        respostas.add(new Resposta(404, "{\"error\":\"model 'modelo-x' not found, try pulling it first\"}"));

        assertThatThrownBy(() -> cliente("ollama", "", raizOllama(), "modelo-x").completar("s", "u"))
                .isInstanceOfSatisfying(IaException.class, e -> {
                    assertThat(e.fatal()).isTrue();
                    assertThat(e.getMessage()).contains("ollama pull modelo-x");
                });
    }

    @Test
    void ollamaFechadoEhFatalComInstrucao() throws IOException {
        int portaLivre;
        try (java.net.ServerSocket s = new java.net.ServerSocket(0)) {
            portaLivre = s.getLocalPort();
        }
        ClienteIaOpenAiCompativel c = cliente("ollama", "", "http://127.0.0.1:" + portaLivre, "modelo-x");

        assertThatThrownBy(() -> c.completar("s", "u"))
                .isInstanceOfSatisfying(IaException.class, e -> {
                    assertThat(e.fatal()).isTrue();
                    assertThat(e.getMessage()).contains("Não foi possível conectar ao Ollama").contains("ollama serve");
                });
        assertThat(c.problema()).hasValueSatisfying(p -> assertThat(p).contains("Não foi possível conectar ao Ollama"));
    }

    @Test
    void verificaSeOModeloDoOllamaFoiBaixado() {
        tags = "{\"models\":[{\"name\":\"llama3.1:latest\"},{\"name\":\"qwen2.5-coder:7b\"}]}";

        assertThat(cliente("ollama", "", raizOllama(), "qwen2.5-coder:7b").problema()).isEmpty();
        assertThat(cliente("ollama", "", raizOllama(), "llama3.1").problema()).isEmpty();   // tag "latest" implícita
        assertThat(cliente("ollama", "", raizOllama(), "qwen2.5-coder:14b").problema())
                .hasValueSatisfying(p -> assertThat(p).contains("ollama pull qwen2.5-coder:14b"));
        tags = null;
        assertThat(cliente("ollama", "", raizOllama(), "x").problema()).hasValueSatisfying(p -> assertThat(p).contains("HTTP 500"));
    }

    @Test
    void provedoresConhecidosTemUrlEModeloPadrao() {
        assertThat(ProvedorIa.porNome(" GROQ ")).hasValue(ProvedorIa.GROQ);
        assertThat(ProvedorIa.porNome("desconhecido")).isEmpty();
        for (ProvedorIa p : ProvedorIa.values()) {
            assertThat(p.baseUrl()).startsWith("http");
            assertThat(p.modeloPadrao()).isNotBlank();
        }
    }
}
