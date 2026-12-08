package br.ufsm.codeanalyzer.ia;

import br.ufsm.codeanalyzer.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cliente HTTP para qualquer provedor compatível com a API {@code /chat/completions} da OpenAI
 * (Groq, OpenAI, Gemini, OpenRouter, Ollama, LM Studio...).
 *
 * <p>Repete automaticamente a chamada em caso de limite de requisições (HTTP 429) ou erro
 * temporário do servidor (5xx), respeitando o cabeçalho {@code Retry-After}.</p>
 */
@Component
public class ClienteIaOpenAiCompativel implements ClienteIa {

    private static final Logger log = LoggerFactory.getLogger(ClienteIaOpenAiCompativel.class);
    private static final Duration ESPERA_MAXIMA = Duration.ofSeconds(30);

    private final ObjectMapper json;
    private final HttpClient http;
    private final String nomeProvedor;
    private final String baseUrl;
    private final String apiKey;
    private final String modelo;
    private final boolean exigeChave;
    private final double temperatura;
    private final Duration timeout;
    private final int maxTentativas;

    public ClienteIaOpenAiCompativel(AppProperties props, ObjectMapper json) {
        AppProperties.Ia ia = props.ia();
        ProvedorIa provedor = ProvedorIa.porNome(ia.provedor()).orElse(null);
        this.json = json;
        this.nomeProvedor = ia.provedor() == null || ia.provedor().isBlank() ? "personalizado" : ia.provedor().trim().toLowerCase();
        this.baseUrl = removerBarraFinal(primeiroPreenchido(ia.baseUrl(), provedor != null ? provedor.baseUrl() : null));
        this.modelo = primeiroPreenchido(ia.modelo(), provedor != null ? provedor.modeloPadrao() : null);
        this.apiKey = ia.apiKey() == null ? "" : ia.apiKey().trim();
        this.exigeChave = provedor == null || provedor.exigeChave();
        this.temperatura = ia.temperatura();
        this.timeout = ia.timeout();
        this.maxTentativas = ia.maxTentativas();
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(ProxySelector.getDefault()) // respeita -Dhttps.proxyHost em redes corporativas
                .build();

        if (configurado()) {
            log.info("IA configurada: {}", descricao());
        } else {
            log.warn("IA NÃO configurada. Defina IA_API_KEY (ou GROQ_API_KEY) e, se necessário, IA_PROVEDOR/IA_MODELO.");
        }
    }

    @Override
    public boolean configurado() {
        return baseUrl != null && modelo != null && (!exigeChave || !apiKey.isEmpty());
    }

    @Override
    public String descricao() {
        return nomeProvedor + " / " + (modelo == null ? "(modelo não definido)" : modelo);
    }

    @Override
    public String completar(String promptSistema, String promptUsuario) {
        if (!configurado()) {
            throw new IaException("A IA não está configurada. Defina a variável de ambiente IA_API_KEY "
                    + "(ou GROQ_API_KEY) e reinicie a aplicação.", true, null);
        }
        HttpRequest requisicao = montarRequisicao(promptSistema, promptUsuario);

        IaException ultimoErro = null;
        for (int tentativa = 1; tentativa <= maxTentativas; tentativa++) {
            try {
                HttpResponse<String> resposta = http.send(requisicao, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                int status = resposta.statusCode();
                if (status >= 200 && status < 300) {
                    return extrairConteudo(resposta.body());
                }
                boolean fatal = status == 401 || status == 403 || status == 404;
                ultimoErro = new IaException("O provedor de IA respondeu HTTP " + status + descricaoStatus(status)
                        + ": " + resumir(resposta.body()), fatal, null);
                if (!(status == 429 || status >= 500)) {
                    throw ultimoErro;
                }
                esperarAntesDeRepetir(tentativa, resposta.headers().firstValue("retry-after").orElse(null));
            } catch (IOException e) {
                ultimoErro = new IaException("Falha de comunicação com o provedor de IA: " + e.getMessage(), e);
                esperarAntesDeRepetir(tentativa, null);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IaException("Chamada à IA interrompida.", e);
            }
        }
        throw ultimoErro;
    }

    private HttpRequest montarRequisicao(String promptSistema, String promptUsuario) {
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("model", modelo);
        corpo.put("temperature", temperatura);
        corpo.put("messages", List.of(
                Map.of("role", "system", "content", promptSistema),
                Map.of("role", "user", "content", promptUsuario)));
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(corpo)));
            if (!apiKey.isEmpty()) {
                builder.header("Authorization", "Bearer " + apiKey);
            }
            return builder.build();
        } catch (IOException | IllegalArgumentException e) {
            throw new IaException("Configuração inválida da IA (verifique IA_BASE_URL): " + e.getMessage(), true, e);
        }
    }

    private String extrairConteudo(String corpo) {
        try {
            JsonNode raiz = json.readTree(corpo);
            JsonNode conteudo = raiz.path("choices").path(0).path("message").path("content");
            if (conteudo.isMissingNode() || conteudo.isNull() || conteudo.asText().isBlank()) {
                throw new IaException("A IA retornou uma resposta vazia.");
            }
            return conteudo.asText();
        } catch (IOException e) {
            throw new IaException("Resposta da IA em formato inesperado: " + resumir(corpo), e);
        }
    }

    private void esperarAntesDeRepetir(int tentativa, String retryAfter) {
        if (tentativa >= maxTentativas) {
            return;
        }
        Duration espera = Duration.ofSeconds(2L << (tentativa - 1));
        if (retryAfter != null) {
            try {
                espera = Duration.ofSeconds(Long.parseLong(retryAfter.trim()));
            } catch (NumberFormatException ignorado) {
                // mantém o backoff exponencial
            }
        }
        if (espera.compareTo(ESPERA_MAXIMA) > 0) {
            espera = ESPERA_MAXIMA;
        }
        log.warn("Chamada à IA falhou (tentativa {}/{}); repetindo em {}s", tentativa, maxTentativas, espera.toSeconds());
        try {
            Thread.sleep(espera.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IaException("Chamada à IA interrompida.", e);
        }
    }

    private static String descricaoStatus(int status) {
        return switch (status) {
            case 401 -> " (chave de API inválida)";
            case 403 -> " (acesso negado)";
            case 404 -> " (modelo ou endereço inexistente; verifique IA_MODELO e IA_BASE_URL)";
            case 413 -> " (requisição grande demais para o modelo)";
            case 429 -> " (limite de requisições atingido)";
            default -> "";
        };
    }

    private static String resumir(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.length() <= 500 ? texto : texto.substring(0, 500) + "…";
    }

    private static String primeiroPreenchido(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a.trim();
        }
        return b == null || b.isBlank() ? null : b.trim();
    }

    private static String removerBarraFinal(String url) {
        if (url == null) {
            return null;
        }
        String u = url;
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        return u;
    }
}
