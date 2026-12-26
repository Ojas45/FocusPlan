package com.focusplan.telegram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.focusplan.planner.TaskService;
import com.focusplan.stats.StatsService;
import com.focusplan.support.IntegrationTest;
import com.focusplan.telegram.TelegramController.LinkResponse;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;

/** The bot from webhook to database, with only the calls to Telegram faked. */
@TestPropertySource(properties = {"app.telegram.bot-token=123:test", "app.telegram.webhook-base-url=https://api.example"})
class TelegramIntegrationTests extends IntegrationTest {

    @MockitoBean TelegramApi api;
    @Autowired TelegramBot bot;
    @Autowired TelegramProperties props;
    @Autowired TelegramLinks links;
    @Autowired TaskService tasks;
    @Autowired StatsService stats;
    @Autowired JdbcClient jdbc;
    @Autowired MeterRegistry metrics;

    private final long chat = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
    private final Map<Long, String> lastSent = new ConcurrentHashMap<>();

    @BeforeEach
    void connected() {
        when(api.username()).thenReturn("TestPlanBot");
        doAnswer(call -> lastSent.put(call.getArgument(0), call.getArgument(1))).when(api).send(anyLong(), anyString());
        bot.connect();
    }

    private ResponseSpec webhook(String secret, long updateId, long chatId, String type, String text) {
        return rest.post().uri(TelegramBot.WEBHOOK_PATH).header("X-Telegram-Bot-Api-Secret-Token", secret)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("update_id", updateId, "message", Map.of("chat", Map.of("id", chatId, "type", type), "text", text)))
                .exchange();
    }

    private String say(long chatId, String text) {
        lastSent.remove(chatId);
        webhook(bot.webhookSecret(), ThreadLocalRandom.current().nextLong(Long.MAX_VALUE), chatId, "private", text)
                .expectStatus().isOk();
        return lastSent.get(chatId);
    }

    private String codeFor(TestUser user) {
        String url = post(user, "/api/v1/telegram/link", null).expectStatus().isOk()
                .expectBody(LinkResponse.class).returnResult().getResponseBody().url();
        assertThat(url).startsWith("https://t.me/TestPlanBot?start=link_").hasSizeLessThan(110);
        return url.substring(url.indexOf('=') + 1);
    }

    private TestUser linkedUser(String timezone) {
        TestUser user = newUser(timezone);
        assertThat(say(chat, "/start " + codeFor(user))).startsWith("Connected to FocusPlan as u***@example.com");
        return user;
    }

    private void addTask(TestUser user, String title) {
        post(user, "/api/v1/tasks", Map.of("title", title, "plannedDate", LocalDate.now(ZoneOffset.UTC).toString()))
                .expectStatus().isCreated();
    }

    private TelegramJobs jobsAt(Instant now) {
        return new TelegramJobs(api, props, links, tasks, stats, jdbc, Clock.fixed(now, ZoneOffset.UTC), metrics);
    }

    @Test
    void registersTheWebhookAndItsSecret() {
        verify(api, atLeastOnce()).setWebhook("https://api.example/api/v1/telegram/webhook", bot.webhookSecret());
        verify(api, never()).deleteWebhook();
        assertThat(bot.webhookSecret()).matches("[0-9a-f]{64}");
    }

    @Test
    void ignoresCallsThatAreNotFromTelegram() {
        webhook("wrong", 1, chat, "private", "/today").expectStatus().isUnauthorized();
        rest.post().uri(TelegramBot.WEBHOOK_PATH).contentType(MediaType.APPLICATION_JSON).body(Map.of("update_id", 1))
                .exchange().expectStatus().isUnauthorized();
        verify(api, never()).send(eq(chat), any());
    }

    @Test
    void linksWithAOneTimeCode() {
        TestUser user = newUser();
        get(user, "/api/v1/telegram").expectStatus().isOk().expectBody()
                .jsonPath("$.available").isEqualTo(true).jsonPath("$.linked").isEqualTo(false);
        assertThat(say(chat, "/today")).startsWith("This chat isn't linked");

        String replaced = codeFor(user);
        String code = codeFor(user);
        assertThat(say(chat, "/start " + replaced)).startsWith("That link has expired");
        assertThat(say(chat, "/start " + code)).startsWith("Connected");
        assertThat(say(chat + 1, "/start " + code)).startsWith("That link has expired");
        get(user, "/api/v1/telegram").expectBody().jsonPath("$.linked").isEqualTo(true)
                .jsonPath("$.reminders").isEqualTo(true).jsonPath("$.reminderTime").isEqualTo("21:00");

        assertThat(say(chat, "/unlink")).startsWith("Disconnected");
        assertThat(say(chat, "/today")).startsWith("This chat isn't linked");
    }

    @Test
    void anExpiredCodeDoesNotLink() {
        TestUser user = newUser();
        String code = codeFor(user);
        jdbc.sql("UPDATE telegram_link_codes SET expires_at = now() - interval '1 second' WHERE user_id = :id")
                .param("id", user.id()).update();
        assertThat(say(chat, "/start " + code)).startsWith("That link has expired");
    }

    @Test
    void aChatThatLinksAnotherAccountLeavesTheFirst() {
        TestUser first = linkedUser("UTC");
        TestUser second = linkedUser("UTC");
        assertThat(links.ofUser(first.id())).isEmpty();
        assertThat(links.ofChat(chat).orElseThrow().userId()).isEqualTo(second.id());
    }

    @Test
    void startsAndStopsSessionsAndShowsTheDay() {
        TestUser user = linkedUser("UTC");
        addTask(user, "Write essay");
        assertThat(say(chat, "/today")).contains("1. Write essay", "Focused today: 0m");
        assertThat(say(chat, "/stop")).startsWith("Nothing is running");

        assertThat(say(chat, "/start@TestPlanBot essay 40")).startsWith("Started: Write essay, 40m.");
        get(user, "/api/v1/focus/sessions/current").expectStatus().isOk().expectBody()
                .jsonPath("$.plannedMinutes").isEqualTo(40).jsonPath("$.status").isEqualTo("RUNNING");
        assertThat(say(chat, "/today")).startsWith("Now: Write essay, 0m of 40m");
        assertThat(say(chat, "/start Something else 10")).startsWith("You're already on Write essay");

        assertThat(say(chat, "/stop")).startsWith("Stopped: 0m on Write essay.");
        get(user, "/api/v1/focus/sessions/current").expectStatus().isNoContent();

        assertThat(say(chat, "/start Call the bank 10")).startsWith("Added to today and started: Call the bank, 10m.");
        assertThat(say(chat, "/today")).contains("2. Call the bank (10m)").doesNotContain("Something else");
    }

    @Test
    void explainsWhatItCannotDo() {
        linkedUser("UTC");
        assertThat(say(chat, "/start")).startsWith("What I can do");
        assertThat(say(chat, "/help")).startsWith("What I can do");
        assertThat(say(chat, "hello")).startsWith("I didn't get that");
        assertThat(say(chat, "/start 7 25")).startsWith("There's no open task 7");
    }

    @Test
    void handlesAResentUpdateOnceAndStaysOutOfGroups() {
        linkedUser("UTC");
        webhook(bot.webhookSecret(), chat, chat, "private", "/start Reading 25").expectStatus().isOk();
        assertThat(lastSent.remove(chat)).startsWith("Added to today");
        webhook(bot.webhookSecret(), chat, chat, "private", "/start Reading 25").expectStatus().isOk();
        assertThat(lastSent).doesNotContainKey(chat);

        webhook(bot.webhookSecret(), chat - 1, chat, "group", "/today").expectStatus().isOk();
        assertThat(lastSent.get(chat)).startsWith("I only work in a private chat");
    }

    @Test
    void aFailingReplyStillAnswersTelegram() {
        doThrow(new TelegramException(0, "down")).when(api).send(anyLong(), anyString());
        webhook(bot.webhookSecret(), chat, chat, "private", "/today").expectStatus().isOk();
    }

    /** 21:00 in Kolkata is 15:30 UTC. */
    @Test
    void checksInOnceAnEveningInTheUsersTimeZone() {
        TestUser user = linkedUser("Asia/Kolkata");
        jdbc.sql("UPDATE telegram_links SET last_reminder_on = NULL WHERE user_id = :id").param("id", user.id()).update();
        lastSent.clear();
        jobsAt(Instant.parse("2030-03-01T15:29:00Z")).sendCheckIns();
        assertThat(lastSent).doesNotContainKey(chat);
        // The host was asleep at nine; the first run after that still sends it.
        jobsAt(Instant.parse("2030-03-01T17:10:00Z")).sendCheckIns();
        assertThat(lastSent.remove(chat)).startsWith("Evening check-in");
        jobsAt(Instant.parse("2030-03-01T17:15:00Z")).sendCheckIns();
        jobsAt(Instant.parse("2030-03-01T19:00:00Z")).sendCheckIns(); // Past midnight there.
        assertThat(lastSent).doesNotContainKey(chat);
        jobsAt(Instant.parse("2030-03-02T15:30:00Z")).sendCheckIns();
        assertThat(lastSent.get(chat)).startsWith("Evening check-in");
    }

    @Test
    void checkInsFollowTheSettings() {
        TestUser user = linkedUser("UTC");
        put(user, "/api/v1/telegram/settings", Map.of("reminders", true, "reminderTime", "18:30")).expectStatus().isOk()
                .expectBody().jsonPath("$.reminderTime").isEqualTo("18:30");
        lastSent.clear();
        jobsAt(Instant.parse("2030-04-01T18:35:00Z")).sendCheckIns();
        assertThat(lastSent.remove(chat)).isNotNull();
        put(user, "/api/v1/telegram/settings", Map.of("reminders", false, "reminderTime", "18:30")).expectStatus().isOk();
        jobsAt(Instant.parse("2030-04-02T18:35:00Z")).sendCheckIns();
        assertThat(lastSent).doesNotContainKey(chat);

        put(user, "/api/v1/telegram/settings", Map.of("reminders", true)).expectStatus().isBadRequest();
        put(newUser(), "/api/v1/telegram/settings", Map.of("reminders", true, "reminderTime", "20:00")).expectStatus().isNotFound();
    }

    @Test
    void retriesAFailedCheckInAndForgetsChatsThatBlockedTheBot() {
        TestUser user = linkedUser("UTC");
        Instant evening = Instant.parse("2030-05-01T21:00:00Z");
        doThrow(new TelegramException(0, "down")).when(api).send(eq(chat), anyString());
        jobsAt(evening).sendCheckIns();
        clearInvocations(api);
        jobsAt(evening.plusSeconds(300)).sendCheckIns();
        verify(api).send(eq(chat), anyString());

        doThrow(new TelegramException(403, "blocked")).when(api).send(eq(chat), anyString());
        jobsAt(evening.plusSeconds(600)).sendCheckIns();
        assertThat(links.ofUser(user.id())).isEmpty();
    }

    @Test
    void saysOnceWhenTimeIsUp() {
        linkedUser("UTC");
        say(chat, "/start Reading 25");
        lastSent.clear();
        jobsAt(Instant.now().plusSeconds(24 * 60)).sendTimeUp();
        assertThat(lastSent).doesNotContainKey(chat);
        jobsAt(Instant.now().plusSeconds(25 * 60 + 1)).sendTimeUp();
        assertThat(lastSent.remove(chat)).startsWith("Time's up: 25m on Reading.");
        jobsAt(Instant.now().plusSeconds(26 * 60)).sendTimeUp();
        assertThat(lastSent).doesNotContainKey(chat);
    }

    @Test
    void cleansUpOldRowsAndUnlinksFromTheWebsite() {
        TestUser user = linkedUser("UTC");
        codeFor(user);
        jobsAt(Instant.now().plusSeconds(3 * 86400)).cleanUp();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM telegram_updates").query(Long.class).single()).isZero();
        delete(user, "/api/v1/telegram/link").expectStatus().isNoContent();
        assertThat(links.ofUser(user.id())).isEmpty();
    }

    @Test
    void retriesConnectingUnlessTheTokenIsWrong() {
        when(api.username()).thenThrow(new TelegramException(401, "bad"));
        bot.connect();
        assertThat(bot.username()).contains("TestPlanBot"); // From the earlier successful connection.
        assertThat(List.of(new TelegramException(401, "").badToken(), new TelegramException(0, "").badToken()))
                .containsExactly(true, false);
    }
}
