package com.focusplan.telegram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** The parts of Telegram's Update object the bot reads. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TelegramUpdate(@JsonProperty("update_id") long updateId, Message message) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Message(Chat chat, String text) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Chat(long id, String type) {
        boolean isPrivate() {
            return "private".equals(type);
        }
    }
}
