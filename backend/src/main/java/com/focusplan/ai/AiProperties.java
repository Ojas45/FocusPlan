package com.focusplan.ai;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code app.ai.*}. With no API key the AI features stay off (503) and everything else works.
 *
 * @param anthropicApiKey from {@code ANTHROPIC_API_KEY}; blank = AI off
 * @param model           Claude model id
 * @param effort          low | medium | high: how much the model thinks before answering
 * @param dailyLimit      AI requests a user may make per local day (breakdowns and on-demand reviews)
 * @param timeout         per-request timeout to the provider
 */
@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(String anthropicApiKey, String model, String effort, Integer dailyLimit, Duration timeout) {

    public AiProperties {
        model = model == null || model.isBlank() ? "claude-opus-5-5" : model;
        effort = effort == null || effort.isBlank() ? "medium" : effort;
        dailyLimit = dailyLimit == null ? 10 : dailyLimit;
        timeout = timeout == null ? Duration.ofSeconds(90) : timeout;
    }

    public boolean configured() {
        return anthropicApiKey != null && !anthropicApiKey.isBlank();
    }
}
