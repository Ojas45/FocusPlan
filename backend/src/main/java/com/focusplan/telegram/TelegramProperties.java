package com.focusplan.telegram;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param botToken       from @BotFather; blank = the bot is off
 * @param webhookBaseUrl this API's public https address. Blank = the app polls Telegram instead (local development)
 * @param apiUrl         Telegram's API
 * @param siteUrl        the website, linked from messages; blank = no link
 */
@ConfigurationProperties(prefix = "app.telegram")
public record TelegramProperties(String botToken, String webhookBaseUrl, String apiUrl, String siteUrl) {

    public TelegramProperties {
        botToken = botToken == null ? "" : botToken.strip();
        webhookBaseUrl = withoutTrailingSlash(webhookBaseUrl);
        apiUrl = apiUrl == null || apiUrl.isBlank() ? "https://api.telegram.org" : withoutTrailingSlash(apiUrl);
        siteUrl = withoutTrailingSlash(siteUrl);
    }

    public boolean enabled() {
        return !botToken.isEmpty();
    }

    /** Never print the token. */
    @Override
    public String toString() {
        return "TelegramProperties[enabled=" + enabled() + ", webhookBaseUrl=" + webhookBaseUrl + "]";
    }

    private static String withoutTrailingSlash(String url) {
        return url == null ? "" : url.strip().replaceAll("/+$", "");
    }
}
