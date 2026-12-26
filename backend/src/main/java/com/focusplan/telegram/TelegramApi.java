package com.focusplan.telegram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The few Bot API calls the bot needs. The token is part of every URL, so this uses its own plain {@link RestClient}
 * (Spring's shared builder would record URLs in metrics) and never passes on the client's own exceptions.
 */
@Component
public class TelegramApi {

    private static final Duration POLL = Duration.ofSeconds(25);
    /** Telegram's limit for one message. */
    private static final int MAX_TEXT = 4096;

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Reply<T>(boolean ok, T result) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Me(@JsonProperty("username") String username) {}

    private final JsonMapper json = JsonMapper.builder().build();
    private final RestClient http;

    @Autowired
    public TelegramApi(TelegramProperties props) {
        this(RestClient.builder().requestFactory(requestFactory()), props);
    }

    TelegramApi(RestClient.Builder builder, TelegramProperties props) {
        this.http = builder.baseUrl(props.apiUrl() + "/bot" + props.botToken()).build();
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        factory.setReadTimeout(POLL.plusSeconds(10));
        return factory;
    }

    /** The bot's username, for t.me links. */
    public String username() {
        Me me = call("getMe", Map.of(), new ParameterizedTypeReference<Reply<Me>>() {});
        return me == null ? null : me.username();
    }

    /** @param commands command to description; fills the menu next to the message box */
    public void setCommands(List<Map.Entry<String, String>> commands) {
        call("setMyCommands", Map.of("commands", commands.stream()
                .map(c -> Map.of("command", c.getKey(), "description", c.getValue())).toList()), ANYTHING);
    }

    public void setWebhook(String url, String secret) {
        call("setWebhook", Map.of("url", url, "secret_token", secret, "allowed_updates", List.of("message")), ANYTHING);
    }

    public void deleteWebhook() {
        call("deleteWebhook", Map.of(), ANYTHING);
    }

    /** Waits up to 25 seconds for updates from {@code offset} on. */
    public List<TelegramUpdate> updates(long offset) {
        List<TelegramUpdate> updates = call("getUpdates",
                Map.of("offset", offset, "timeout", POLL.toSeconds(), "allowed_updates", List.of("message")),
                new ParameterizedTypeReference<Reply<List<TelegramUpdate>>>() {});
        return updates == null ? List.of() : updates;
    }

    /** Plain text, so nothing a user typed can be read as formatting. */
    public void send(long chatId, String text) {
        String fitted = text.length() <= MAX_TEXT ? text : text.substring(0, MAX_TEXT - 1) + "…";
        call("sendMessage", Map.of("chat_id", chatId, "text", fitted, "link_preview_options", Map.of("is_disabled", true)),
                ANYTHING);
    }

    private static final ParameterizedTypeReference<Reply<Object>> ANYTHING = new ParameterizedTypeReference<>() {};

    private <T> T call(String method, Map<String, ?> body, ParameterizedTypeReference<Reply<T>> type) {
        try {
            // As text, so the request has a Content-Length: an object body would be sent in chunks.
            Reply<T> reply = http.post().uri("/" + method).contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(body))
                    .retrieve().body(type);
            return reply == null ? null : reply.result();
        } catch (RestClientResponseException e) {
            throw new TelegramException(e.getStatusCode().value(), method + " answered " + e.getStatusCode().value());
        } catch (RestClientException e) {
            throw new TelegramException(0, method + " failed: Telegram couldn't be reached");
        }
    }
}
