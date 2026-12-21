package com.focusplan.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class OpenAiCompatibleLlmClientTest {

    private static final LlmRequest REQUEST = new LlmRequest("Be brief.", "Plan my week",
            Map.of("type", "object", "properties", Map.of("ok", Map.of("type", "boolean"))), 1000);

    private MockRestServiceServer server;

    private OpenAiCompatibleLlmClient client(String provider, String model) {
        AiProperties props = new AiProperties(provider, null, "test-key", null, model, null, null, Duration.ofSeconds(5), null);
        RestClient.Builder builder = OpenAiCompatibleLlmClient.configure(RestClient.builder(), props);
        server = MockRestServiceServer.bindTo(builder).build();
        return new OpenAiCompatibleLlmClient(builder.build(), props);
    }

    private static String reply(String content, String finishReason) {
        return """
                {"choices":[{"message":{"role":"assistant","content":%s},"finish_reason":"%s"}]}"""
                .formatted(content == null ? "null" : '"' + content.replace("\"", "\\\"").replace("\n", "\\n") + '"',
                        finishReason);
    }

    @Test
    void sendsAStrictSchemaRequestToGroqAndReturnsTheContent() {
        OpenAiCompatibleLlmClient groq = client("groq", null);
        server.expect(requestTo("https://api.groq.com/openai/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(jsonPath("$.model").value("openai/gpt-oss-120b"))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[0].content").value(org.hamcrest.Matchers.containsString("JSON Schema")))
                .andExpect(jsonPath("$.messages[1].content").value("Plan my week"))
                .andExpect(jsonPath("$.response_format.type").value("json_schema"))
                .andExpect(jsonPath("$.response_format.json_schema.strict").value(true))
                .andExpect(jsonPath("$.max_tokens").value(4000))
                .andExpect(jsonPath("$.provider").doesNotExist())
                .andExpect(jsonPath("$.reasoning_effort").doesNotExist())
                .andRespond(withSuccess(reply("{\"ok\":true}", "stop"), MediaType.APPLICATION_JSON));

        assertThat(groq.generateJson(REQUEST)).isEqualTo("{\"ok\":true}");
        assertThat(groq.providerName()).isEqualTo("Groq");
        server.verify();
    }

    @Test
    void geminiUsesGooglesOpenAiCompatibleEndpoint() {
        OpenAiCompatibleLlmClient gemini = client("gemini", null);
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(jsonPath("$.model").value("gemini-3.5-flash-lite"))
                .andExpect(jsonPath("$.provider").doesNotExist())
                .andRespond(withSuccess(reply("{\"ok\":true}", "stop"), MediaType.APPLICATION_JSON));
        assertThat(gemini.generateJson(REQUEST)).isEqualTo("{\"ok\":true}");
        assertThat(gemini.providerName()).isEqualTo("Google’s Gemini");
        server.verify();
    }

    @Test
    void aiEffortIsSentAsReasoningEffortAndDroppedIfTheModelRejectsIt() {
        AiProperties props = new AiProperties("gemini", null, "test-key", null, null, " High ", null,
                Duration.ofSeconds(5), null);
        RestClient.Builder builder = OpenAiCompatibleLlmClient.configure(RestClient.builder(), props);
        server = MockRestServiceServer.bindTo(builder).build();
        OpenAiCompatibleLlmClient gemini = new OpenAiCompatibleLlmClient(builder.build(), props);
        server.expect(jsonPath("$.reasoning_effort").value("high")).andRespond(withBadRequest());
        server.expect(jsonPath("$.reasoning_effort").doesNotExist())
                .andExpect(jsonPath("$.response_format.type").value("json_object"))
                .andRespond(withSuccess(reply("{\"ok\":true}", "stop"), MediaType.APPLICATION_JSON));
        assertThat(gemini.generateJson(REQUEST)).isEqualTo("{\"ok\":true}");
        server.verify();
    }

    @Test
    void openRouterGetsFallbackModelsAndOnlyHostsThatSupportTheParameters() {
        OpenAiCompatibleLlmClient openRouter = client("openrouter", "a/one:free, b/two:free");
        server.expect(requestTo("https://openrouter.ai/api/v1/chat/completions"))
                .andExpect(jsonPath("$.model").value("a/one:free"))
                .andExpect(jsonPath("$.models[1]").value("b/two:free"))
                .andExpect(jsonPath("$.provider.require_parameters").value(true))
                .andRespond(withSuccess(reply("{\"ok\":true}", "stop"), MediaType.APPLICATION_JSON));
        openRouter.generateJson(REQUEST);
        server.verify();
    }

    @Test
    void aProviderThatRejectsSchemaOutputIsAskedAgainInJsonMode() {
        OpenAiCompatibleLlmClient xai = client("xai", "grok-test");
        server.expect(jsonPath("$.response_format.type").value("json_schema")).andRespond(withBadRequest());
        server.expect(requestTo("https://api.x.ai/v1/chat/completions"))
                .andExpect(jsonPath("$.response_format.type").value("json_object"))
                .andRespond(withSuccess(reply("```json\n{\"ok\":true}\n```", "stop"), MediaType.APPLICATION_JSON));
        assertThat(xai.generateJson(REQUEST)).as("code fences are removed").isEqualTo("{\"ok\":true}");
        server.verify();
    }

    @Test
    void cutOffRefusedAndFailedRepliesBecomeTheRightErrors() {
        OpenAiCompatibleLlmClient truncating = client("groq", null);
        server.expect(requestTo(org.hamcrest.Matchers.endsWith("/chat/completions")))
                .andRespond(withSuccess(reply("{\"ok\":", "length"), MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> truncating.generateJson(REQUEST)).isInstanceOf(LlmException.class)
                .extracting(e -> ((LlmException) e).kind()).isEqualTo(LlmException.Kind.TRUNCATED);

        OpenAiCompatibleLlmClient refusing = client("groq", null);
        server.expect(requestTo(org.hamcrest.Matchers.endsWith("/chat/completions")))
                .andRespond(withSuccess("""
                        {"choices":[{"message":{"content":null,"refusal":"I can't help with that."},"finish_reason":"stop"}]}""",
                        MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> refusing.generateJson(REQUEST)).extracting(e -> ((LlmException) e).kind())
                .isEqualTo(LlmException.Kind.REFUSED);

        OpenAiCompatibleLlmClient limited = client("groq", null);
        server.expect(requestTo(org.hamcrest.Matchers.endsWith("/chat/completions")))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThatThrownBy(() -> limited.generateJson(REQUEST)).extracting(e -> ((LlmException) e).kind())
                .isEqualTo(LlmException.Kind.FAILED);
    }

    @Test
    void anUnknownProviderTurnsAiOffInsteadOfFailingStartup() {
        AiProperties typo = new AiProperties("gemeni", null, "k", null, null, null, null, null, null);
        assertThat(new AiConfig().llmClient(typo).isAvailable()).isFalse();
    }

    @Test
    void settingsPickTheProviderDefaults() {
        AiProperties none = new AiProperties(null, null, null, null, null, null, null, null, null);
        assertThat(none.chosenProvider()).isEqualTo(AiProperties.Provider.ANTHROPIC);
        assertThat(none.configured()).isFalse();
        assertThat(none.models()).containsExactly("claude-opus-5-5");
        assertThat(none.effort()).isNull();
        assertThat(none.claudeEffort()).isEqualTo("medium");

        AiProperties groq = new AiProperties(" Groq ", null, "k", null, null, null, null, null, null);
        assertThat(groq.configured()).isTrue();
        assertThat(groq.resolvedBaseUrl()).isEqualTo("https://api.groq.com/openai/v1");

        AiProperties custom = new AiProperties("xai", "claude-key-only", null, "https://example.test/v1/", "m1,m2",
                null, null, null, null);
        assertThat(custom.configured()).as("needs AI_API_KEY, not the Claude key").isFalse();
        assertThat(custom.resolvedBaseUrl()).isEqualTo("https://example.test/v1");
        assertThat(custom.models()).isEqualTo(List.of("m1", "m2"));
    }
}
