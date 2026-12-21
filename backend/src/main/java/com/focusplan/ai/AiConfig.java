package com.focusplan.ai;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    @Bean
    LlmClient llmClient(AiProperties properties) {
        try {
            properties.chosenProvider();
        } catch (IllegalArgumentException e) {
            // A typo in AI_PROVIDER turns the AI features off; it mustn't stop the whole app from starting.
            log.error("AI_PROVIDER '{}' isn't known (use one of {}); AI features are off", properties.provider(),
                    Arrays.toString(AiProperties.Provider.values()).toLowerCase());
            return new DisabledLlmClient();
        }
        if (!properties.configured()) {
            return new DisabledLlmClient();
        }
        if (properties.chosenProvider() != AiProperties.Provider.ANTHROPIC) {
            return new OpenAiCompatibleLlmClient(RestClient.builder(), properties);
        }
        return new AnthropicLlmClient(AnthropicOkHttpClient.builder()
                .apiKey(properties.anthropicApiKey())
                .timeout(properties.timeout())
                .maxRetries(2)
                .build(), properties);
    }
}
