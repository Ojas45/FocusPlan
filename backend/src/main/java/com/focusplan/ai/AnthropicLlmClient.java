package com.focusplan.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaJsonOutputFormat;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link LlmClient} on the Claude Messages API, using structured outputs so the reply follows the schema.
 *
 * <p>Uses the beta endpoint for server-side fallbacks: if the model declines a request, the API retries it on a
 * fallback model chosen for the refusal's category, so a rare false positive doesn't fail the feature.
 */
public class AnthropicLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(AnthropicLlmClient.class);

    private final AnthropicClient client;
    private final AiProperties properties;

    public AnthropicLlmClient(AnthropicClient client, AiProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    @Override
    public String providerName() {
        return AiProperties.Provider.ANTHROPIC.displayName;
    }

    @Override
    public String generateJson(LlmRequest request) {
        BetaJsonOutputFormat.Schema.Builder schema = BetaJsonOutputFormat.Schema.builder();
        for (Map.Entry<String, Object> e : request.schema().entrySet()) {
            schema.putAdditionalProperty(e.getKey(), JsonValue.from(e.getValue()));
        }
        MessageCreateParams params = MessageCreateParams.builder()
                .model(properties.models().getFirst())
                .maxTokens(request.maxTokens())
                .system(request.system())
                .addUserMessage(request.prompt())
                .outputConfig(BetaOutputConfig.builder()
                        .effort(BetaOutputConfig.Effort.of(properties.claudeEffort()))
                        .format(BetaJsonOutputFormat.builder().schema(schema.build()).build())
                        .build())
                .fallbacksDefault()
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .build();

        BetaMessage message;
        try {
            message = client.beta().messages().create(params);
        } catch (AnthropicException e) {
            log.warn("Claude request failed: {}", e.getMessage());
            throw new LlmException(LlmException.Kind.FAILED, "The AI provider returned an error", e);
        }
        BetaStopReason stop = message.stopReason().orElse(null);
        if (BetaStopReason.REFUSAL.equals(stop)) {
            throw new LlmException(LlmException.Kind.REFUSED, "The model declined the request");
        }
        if (BetaStopReason.MAX_TOKENS.equals(stop)) {
            throw new LlmException(LlmException.Kind.TRUNCATED, "The reply was cut off");
        }
        return message.content().stream()
                .flatMap(block -> block.text().stream())
                .map(text -> text.text())
                .collect(Collectors.joining());
    }
}
