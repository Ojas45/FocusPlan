package com.focusplan.ai;

import com.focusplan.ai.AiProperties.Provider;
import java.net.http.HttpClient;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link LlmClient} for OpenAI-compatible chat-completions APIs: Google Gemini, Groq, xAI (Grok) and OpenRouter.
 *
 * <p>Asks for strict JSON-schema output and also states the schema in the system prompt, and passes {@code AI_EFFORT}
 * as {@code reasoning_effort} when it is set. A provider or model that rejects the request (HTTP 400, e.g. no
 * JSON-schema output or no reasoning setting) is asked once more in plain JSON mode without the effort;
 * {@link StructuredAi} still validates whatever comes back.
 */
public class OpenAiCompatibleLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleLlmClient.class);
    /** Reasoning models spend output tokens on thinking, so allow more than the answer itself needs. */
    static final int REASONING_ALLOWANCE = 4;

    private final ObjectMapper json = JsonMapper.builder().build();
    private final RestClient http;
    private final AiProperties properties;
    private final Provider provider;

    public OpenAiCompatibleLlmClient(RestClient.Builder builder, AiProperties properties) {
        this(configure(builder.clone(), properties).requestFactory(requestFactory(properties)).build(), properties);
    }

    /** For tests: {@code http} must already point at the provider and carry the key. */
    OpenAiCompatibleLlmClient(RestClient http, AiProperties properties) {
        this.http = http;
        this.properties = properties;
        this.provider = properties.chosenProvider();
    }

    static RestClient.Builder configure(RestClient.Builder builder, AiProperties properties) {
        RestClient.Builder b = builder.baseUrl(properties.resolvedBaseUrl())
                .defaultHeader("Authorization", "Bearer " + properties.apiKey());
        if (properties.chosenProvider() == Provider.OPENROUTER) {
            b.defaultHeader("X-Title", "FocusPlan");
        }
        return b;
    }

    private static JdkClientHttpRequestFactory requestFactory(AiProperties properties) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(10)).build());
        factory.setReadTimeout(properties.timeout());
        return factory;
    }

    @Override
    public String providerName() {
        return provider.displayName;
    }

    @Override
    public String generateJson(LlmRequest request) {
        try {
            return send(request, true);
        } catch (HttpClientErrorException.BadRequest e) {
            log.info("{} rejected the request ({}), retrying in plain JSON mode without reasoning_effort", provider,
                    e.getResponseBodyAsString());
            return send(request, false);
        }
    }

    private String send(LlmRequest request, boolean schemaMode) {
        String reply;
        try {
            reply = http.post().uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(body(request, schemaMode)))
                    .retrieve()
                    .body(String.class);
        } catch (HttpClientErrorException.BadRequest e) {
            if (schemaMode) throw e;
            throw failed(e);
        } catch (RestClientException e) {
            throw failed(e);
        }
        return contentOf(reply);
    }

    private LlmException failed(RestClientException e) {
        log.warn("{} request failed: {}", provider, e.getMessage());
        return new LlmException(LlmException.Kind.FAILED, "The AI provider returned an error", e);
    }

    Map<String, Object> body(LlmRequest request, boolean schemaMode) throws JacksonException {
        String system = request.system() + "\n\nAnswer with only a JSON object, no other text, matching this JSON "
                + "Schema:\n" + json.writeValueAsString(request.schema());
        List<String> models = properties.models();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", models.getFirst());
        if (provider == Provider.OPENROUTER) {
            if (models.size() > 1) body.put("models", models);
            // Only route to hosts that support the parameters we send.
            body.put("provider", Map.of("require_parameters", true));
        }
        body.put("messages", List.of(Map.of("role", "system", "content", system),
                Map.of("role", "user", "content", request.prompt())));
        body.put("max_tokens", request.maxTokens() * REASONING_ALLOWANCE);
        if (schemaMode && properties.effort() != null) {
            body.put("reasoning_effort", properties.effort());
        }
        body.put("response_format", schemaMode
                ? Map.of("type", "json_schema", "json_schema",
                        Map.of("name", "answer", "strict", true, "schema", request.schema()))
                : Map.of("type", "json_object"));
        return body;
    }

    String contentOf(String reply) {
        JsonNode choice;
        try {
            choice = json.readTree(reply).path("choices").path(0);
        } catch (JacksonException e) {
            throw new LlmException(LlmException.Kind.FAILED, "The AI provider sent an unreadable reply", e);
        }
        if (choice.isMissingNode()) {
            throw new LlmException(LlmException.Kind.FAILED, "The AI provider sent no answer");
        }
        JsonNode message = choice.path("message");
        if (message.hasNonNull("refusal") && !message.path("refusal").asString().isBlank()) {
            throw new LlmException(LlmException.Kind.REFUSED, "The model declined the request");
        }
        if ("length".equals(choice.path("finish_reason").asString(""))) {
            throw new LlmException(LlmException.Kind.TRUNCATED, "The reply was cut off");
        }
        return stripFences(message.path("content").asString(""));
    }

    /** Some models wrap JSON in a Markdown code fence even when asked not to. */
    static String stripFences(String content) {
        String s = content.strip();
        if (s.startsWith("```")) {
            int firstLine = s.indexOf('\n');
            int close = s.lastIndexOf("```");
            if (firstLine > 0 && close > firstLine) s = s.substring(firstLine + 1, close).strip();
        }
        return s;
    }
}
