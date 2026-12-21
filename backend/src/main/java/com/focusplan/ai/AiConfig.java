package com.focusplan.ai;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class AiConfig {

    @Bean
    LlmClient llmClient(AiProperties properties) {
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
