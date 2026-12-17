package br.ufsm.codeanalyzer.web;

import br.ufsm.codeanalyzer.IaFalsa;
import br.ufsm.codeanalyzer.analise.AnaliseDto;
import br.ufsm.codeanalyzer.analise.StatusAnalise;
import br.ufsm.codeanalyzer.ia.ClienteIa;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class AnaliseApiTest {

    static final String CODIGO = "public class Soma {\n    public int somar(int a, int b) {\n        return a + b;\n    }\n}\n";
    static final String TESTE = """
            import org.junit.jupiter.api.Test;
            import static org.junit.jupiter.api.Assertions.assertEquals;
            class SomaTest {
                @Test void soma() { assertEquals(5, new Soma().somar(2, 3)); }
            }
            """;

    @TestConfiguration
    static class Config {
        @Bean
        @Primary
        IaFalsa iaFalsa() {
            return new IaFalsa();
        }
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    IaFalsa ia;
    @Autowired
    ClienteIa clienteIa;
    @Autowired
    ObjectMapper json;
    @LocalServerPort
    int porta;

    @BeforeEach
    void reiniciar() {
        ia.codigos.clear();
        ia.erro = null;
        ia.configurada = true;
        ia.atrasoMs = 0;
        ia.problema = null;
        ia.codigos.add(TESTE);
    }

    @Test
    void usaAIaFalsa() {
        assertThat(clienteIa).isSameAs(ia);
    }

    @Test
    void infoListaLinguagensEStatusDaIa() throws Exception {
        mvc.perform(get("/api/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ia.configurada").value(true))
                .andExpect(jsonPath("$.linguagens[?(@.id=='java')].executavel").value(true))
                .andExpect(jsonPath("$.linguagens[?(@.id=='typescript')].executavel").value(false))
                .andExpect(jsonPath("$.limites.maxArquivos").value(15));
    }

    @Test
    void fluxoCompletoComCodigoColadoEmJson() throws Exception {
        MvcResult r = mvc.perform(post("/api/analises").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":" + json.writeValueAsString(CODIGO) + ",\"linguagem\":\"java\"}"))
                .andExpect(status().isAccepted())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.arquivos[0].caminho").value("Soma.java"))
                .andExpect(jsonPath("$.arquivos[0].metricas.funcoes[0].nome").exists())
                .andExpect(jsonPath("$.arquivos[0].metricas.linhasCodigo").isNumber())
                .andExpect(jsonPath("$.arquivos[0].metricasTestes").doesNotExist())
                .andReturn();
        String id = json.readTree(r.getResponse().getContentAsString()).get("id").asText();

        JsonNode fim = aguardar(id);
        assertThat(fim.get("status").asText()).isEqualTo("CONCLUIDA");
        JsonNode arq = fim.get("arquivos").get(0);
        assertThat(arq.at("/execucao/situacao").asText()).isEqualTo("APROVADO");
        assertThat(arq.at("/execucao/cobertura/linhasExecutadas").asInt()).isPositive();
        assertThat(arq.get("nomeArquivoTeste").asText()).isEqualTo("SomaTest.java");
        assertThat(arq.at("/metricasTestes/assercoes").asInt()).isPositive();

        MvcResult download = mvc.perform(get("/api/analises/{id}/download", id))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/zip"))
                .andReturn();
        Map<String, String> entradas = lerZip(download.getResponse().getContentAsByteArray());
        assertThat(entradas).containsKeys("RELATORIO.md", "testes/SomaTest.java");
        assertThat(entradas.get("RELATORIO.md")).contains("Soma.java").contains("Aprovado");
    }

    @Test
    void enviaArquivoUnicoEProjetoZip() throws Exception {
        mvc.perform(multipart("/api/analises").file(new MockMultipartFile("arquivo", "Soma.java", "text/x-java",
                        CODIGO.getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.origem").value("Arquivo Soma.java"));

        ia.codigos.add(TESTE);
        byte[] zip = criarZip(Map.of(
                "projeto/src/main/java/Soma.java", CODIGO,
                "projeto/src/test/java/SomaExistenteTest.java", "class SomaExistenteTest {}",
                "projeto/node_modules/lib/x.js", "x"));
        mvc.perform(multipart("/api/analises").file(new MockMultipartFile("arquivo", "projeto.zip", "application/zip", zip)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.arquivos.length()").value(1))
                .andExpect(jsonPath("$.ignorados[0]").value("projeto/src/test/java/SomaExistenteTest.java (arquivo de teste existente)"));
    }

    @Test
    void errosDeEntradaViramProblemDetailEmPortugues() throws Exception {
        mvc.perform(multipart("/api/analises").param("codigo", "  ").param("linguagem", "java"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Cole algum código antes de enviar."));
        mvc.perform(multipart("/api/analises").file(new MockMultipartFile("arquivo", "foto.png", "image/png", new byte[]{1, 2})))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("não suportada")));
        mvc.perform(post("/api/analises").contentType(MediaType.APPLICATION_JSON).content("{\"codigo\":\"x\",\"linguagem\":\"cobol\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/analises/inexistente"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").exists());
    }

    @Test
    void recusaQuandoAIaNaoEstaConfigurada() throws Exception {
        ia.configurada = false;
        mvc.perform(post("/api/analises").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"class A {}\",\"linguagem\":\"java\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("IA_API_KEY")));
    }

    @Test
    void recusaQuandoOOllamaNaoEstaDisponivel() throws Exception {
        ia.problema = "Não foi possível conectar ao Ollama. Rode: ollama serve";
        mvc.perform(get("/api/info"))
                .andExpect(jsonPath("$.ia.problema").value(ia.problema));
        mvc.perform(post("/api/analises").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"class A {}\",\"linguagem\":\"java\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value(ia.problema));
    }

    @Test
    void cancelaUmaAnaliseEmAndamento() throws Exception {
        ia.atrasoMs = 30_000;
        String id = criar();
        Thread.sleep(300);
        mvc.perform(post("/api/analises/{id}/cancelar", id)).andExpect(status().isAccepted());

        assertThat(aguardar(id).get("status").asText()).isEqualTo(StatusAnalise.CANCELADA.name());
        mvc.perform(post("/api/analises/{id}/cancelar", id)).andExpect(status().isConflict());
    }

    @Test
    void eventosEmTempoRealViaSse() throws Exception {
        String id = criar();
        HttpResponse<String> resposta = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + porta + "/api/analises/" + id + "/eventos"))
                        .timeout(Duration.ofSeconds(60)).build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(resposta.statusCode()).isEqualTo(200);
        assertThat(resposta.headers().firstValue("Content-Type")).hasValueSatisfying(v -> assertThat(v).startsWith("text/event-stream"));
        assertThat(resposta.body()).contains("event:etapa", "event:tentativa", "event:arquivo", "event:fim");

        // Reconexão: apenas eventos posteriores ao último recebido
        HttpResponse<String> retomada = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + porta + "/api/analises/" + id + "/eventos"))
                        .header("Last-Event-ID", "1000").timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(retomada.body()).doesNotContain("event:");
    }

    static final String TESTE_DOIS = """
            import org.junit.jupiter.api.Test;
            import static org.junit.jupiter.api.Assertions.assertEquals;
            class SomaTest {
                @Test void soma() { assertEquals(5, new Soma().somar(2, 3)); }
                @Test void zero() { assertEquals(0, new Soma().somar(0, 0)); }
            }
            """;

    @Test
    void executaTodosOsTestesOuApenasOsSelecionados() throws Exception {
        ia.codigos.clear();
        ia.codigos.add(TESTE_DOIS);
        String id = criar();
        JsonNode fim = aguardar(id);
        assertThat(fim.at("/arquivos/0/execucao/casos")).hasSize(2);
        assertThat(fim.at("/arquivos/0/execucao/casos/0/id").asText()).isEqualTo("SomaTest#soma()");
        assertThat(fim.at("/arquivos/0/execucaoManual").isNull()).isTrue();

        // Sem corpo: executa tudo
        mvc.perform(post("/api/analises/{id}/execucoes", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executandoTestes").value(false))
                .andExpect(jsonPath("$.arquivos[0].execucaoManual.selecao").isEmpty())
                .andExpect(jsonPath("$.arquivos[0].execucaoManual.resultado.situacao").value("APROVADO"))
                .andExpect(jsonPath("$.arquivos[0].execucaoManual.resultado.testesExecutados").value(2))
                .andExpect(jsonPath("$.arquivos[0].execucaoManual.resultado.casos.length()").value(2));

        // Apenas um teste
        mvc.perform(post("/api/analises/{id}/execucoes", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"arquivos\":[{\"indice\":0,\"testes\":[\"SomaTest#zero()\"]}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.arquivos[0].execucaoManual.selecao[0]").value("SomaTest#zero()"))
                .andExpect(jsonPath("$.arquivos[0].execucaoManual.resultado.testesExecutados").value(1))
                .andExpect(jsonPath("$.arquivos[0].execucaoManual.resultado.casos[0].nome").value("zero()"))
                .andExpect(jsonPath("$.arquivos[0].execucaoManual.resultado.casos[0].status").value("PASSOU"))
                // a execução original da análise é preservada
                .andExpect(jsonPath("$.arquivos[0].execucao.testesExecutados").value(2));

        mvc.perform(post("/api/analises/{id}/execucoes", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"arquivos\":[{\"indice\":7}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("inexistente")));
        mvc.perform(post("/api/analises/{id}/execucoes", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"arquivos\":[{\"indice\":0,\"testes\":[\"a\\nb\"]}]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/analises/{id}/execucoes", "nao-existe")).andExpect(status().isNotFound());
    }

    @Test
    void naoExecutaTestesDeAnaliseEmAndamento() throws Exception {
        ia.atrasoMs = 30_000;
        String id = criar();
        mvc.perform(post("/api/analises/{id}/execucoes", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("terminar")));
        mvc.perform(post("/api/analises/{id}/cancelar", id)).andExpect(status().isAccepted());
        aguardar(id);
    }

    private String criar() throws Exception {
        MvcResult r = mvc.perform(post("/api/analises").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":" + json.writeValueAsString(CODIGO) + ",\"linguagem\":\"java\"}"))
                .andExpect(status().isAccepted()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("id").asText();
    }

    private JsonNode aguardar(String id) throws Exception {
        long limite = System.currentTimeMillis() + 90_000;
        while (System.currentTimeMillis() < limite) {
            String corpo = mvc.perform(get("/api/analises/{id}", id)).andReturn().getResponse().getContentAsString();
            AnaliseDto dto = json.readValue(corpo, AnaliseDto.class);
            if (dto.status().terminal()) {
                return json.readTree(corpo);
            }
            Thread.sleep(100);
        }
        throw new AssertionError("A análise não terminou a tempo");
    }

    private static byte[] criarZip(Map<String, String> arquivos) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (var e : arquivos.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static Map<String, String> lerZip(byte[] bytes) throws Exception {
        Map<String, String> r = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                r.put(e.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return r;
    }
}
