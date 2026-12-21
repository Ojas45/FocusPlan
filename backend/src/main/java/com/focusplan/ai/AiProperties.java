package com.focusplan.ai;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code app.ai.*}. With no key for the chosen provider the AI features stay off (503) and everything else works.
 *
 * @param provider        {@code anthropic}, {@code gemini}, {@code groq}, {@code xai} or {@code openrouter}; blank =
 *                        anthropic
 * @param anthropicApiKey from {@code ANTHROPIC_API_KEY}, for {@code anthropic}
 * @param apiKey          from {@code AI_API_KEY}, for the OpenAI-compatible providers
 * @param baseUrl         optional override of the provider's API address
 * @param model           model id, or several separated by commas (OpenRouter tries them in order); blank = the
 *                        provider's default
 * @param effort          how much the model thinks before answering (low | medium | high; Gemini also minimal,
 *                        Claude also xhigh | max); blank = Claude medium, other providers their own default
 * @param dailyLimit      AI requests a user may make per local day (breakdowns and on-demand reviews)
 * @param timeout         per-request timeout to the provider
 * @param chatDailyLimit  assistant chat messages a user may send per local day (counted apart from dailyLimit)
 */
@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(String provider, String anthropicApiKey, String apiKey, String baseUrl, String model,
        String effort, Integer dailyLimit, Duration timeout, Integer chatDailyLimit) {

    public enum Provider {
        ANTHROPIC("Anthropic’s Claude", null, "claude-opus-5-5"),
        GEMINI("Google’s Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-3.5-flash-lite"),
        GROQ("Groq", "https://api.groq.com/openai/v1", "openai/gpt-oss-120b"),
        XAI("xAI’s Grok", "https://api.x.ai/v1", "grok-4-fast"),
        OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", "z-ai/glm-5.3:free,nvidia/nemotron-3.5-super-vl:free");

        final String displayName;
        final String baseUrl;
        final String defaultModel;

        Provider(String displayName, String baseUrl, String defaultModel) {
            this.displayName = displayName;
            this.baseUrl = baseUrl;
            this.defaultModel = defaultModel;
        }
    }

    public AiProperties {
        effort = effort == null || effort.isBlank() ? null : effort.strip().toLowerCase(Locale.ROOT);
        dailyLimit = dailyLimit == null ? 10 : dailyLimit;
        timeout = timeout == null ? Duration.ofSeconds(90) : timeout;
        chatDailyLimit = chatDailyLimit == null ? 40 : chatDailyLimit;
    }

    public Provider chosenProvider() {
        if (provider == null || provider.isBlank()) return Provider.ANTHROPIC;
        return Provider.valueOf(provider.strip().toUpperCase(Locale.ROOT));
    }

    /** Claude always takes an effort; medium unless AI_EFFORT says otherwise. */
    public String claudeEffort() {
        return effort == null ? "medium" : effort;
    }

    public boolean configured() {
        String key = chosenProvider() == Provider.ANTHROPIC ? anthropicApiKey : apiKey;
        return key != null && !key.isBlank();
    }

    /** The models to use, first choice first. */
    public List<String> models() {
        String list = model == null || model.isBlank() ? chosenProvider().defaultModel : model;
        return Arrays.stream(list.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    public String resolvedBaseUrl() {
        String url = baseUrl == null || baseUrl.isBlank() ? chosenProvider().baseUrl : baseUrl.strip();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
