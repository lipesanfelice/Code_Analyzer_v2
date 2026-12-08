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
        servidor.start();
    }

    @AfterEach
    void parar() {
        servidor.stop(0);
    }

    ClienteIaOpenAiCompativel cliente(String provedor, String chave) {
        AppProperties base = Configuracoes.padrao();
        String url = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1/";
        AppProperties props = new AppProperties(
                new AppProperties.Ia(provedor, url, chave, "modelo-x", 0.3, Duration.ofSeconds(10), 3, true),
                base.execucao(), base.entrada(), base.jobs());
        return new ClienteIaOpenAiCompativel(props, json);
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
        ClienteIaOpenAiCompativel semChave = cliente("ollama", "");
        respostas.add(new Resposta(200, ok("x")));
        semChave.completar("s", "u");
        assertThat(autorizacoes.get(0)).isNull();
        assertThat(cliente("groq", "k").descricao()).isEqualTo("groq / modelo-x");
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
