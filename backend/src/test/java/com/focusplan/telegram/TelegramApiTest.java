package com.focusplan.telegram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class TelegramApiTest {

    private static final String TOKEN = "123:not-a-real-token";
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer telegram = MockRestServiceServer.bindTo(builder).build();
    private final TelegramProperties props = new TelegramProperties(TOKEN, "", "https://tg.example/", "");
    private final TelegramApi api = new TelegramApi(builder, props);

    @Test
    void readsUpdatesAndSkipsFieldsItDoesNotKnow() {
        telegram.expect(requestTo("https://tg.example/bot" + TOKEN + "/getUpdates")).andExpect(jsonPath("$.offset").value(7))
                .andRespond(withSuccess("""
                        {"ok":true,"result":[{"update_id":7,"message":{"message_id":1,"date":5,"from":{"id":9},
                         "chat":{"id":9,"type":"private","first_name":"Ada"},"text":"/today"}}]}""", MediaType.APPLICATION_JSON));
        assertThat(api.updates(7)).isEqualTo(List.of(
                new TelegramUpdate(7, new TelegramUpdate.Message(new TelegramUpdate.Chat(9, "private"), "/today"))));
    }

    @Test
    void cutsMessagesToTelegramsLimit() {
        telegram.expect(requestTo("https://tg.example/bot" + TOKEN + "/sendMessage"))
                .andExpect(jsonPath("$.text").value("x".repeat(4095) + "…"))
                .andRespond(withSuccess("{\"ok\":true,\"result\":{}}", MediaType.APPLICATION_JSON));
        api.send(9, "x".repeat(5000));
        telegram.verify();
    }

    @Test
    void failuresNeverMentionTheToken() {
        telegram.expect(requestTo("https://tg.example/bot" + TOKEN + "/sendMessage")).andRespond(withStatus(HttpStatus.FORBIDDEN));
        TelegramException blocked = catchThrowableOfType(TelegramException.class, () -> api.send(9, "hi"));
        assertThat(blocked.chatGone()).isTrue();
        telegram.reset();
        telegram.expect(requestTo("https://tg.example/bot" + TOKEN + "/getMe")).andRespond(withException(new IOException("x")));
        TelegramException unreachable = catchThrowableOfType(TelegramException.class, api::username);
        for (TelegramException e : List.of(blocked, unreachable)) {
            assertThat(e.getMessage()).doesNotContain(TOKEN);
            assertThat(e.getCause()).isNull();
        }
        assertThat(props.toString()).doesNotContain(TOKEN);
    }
}
