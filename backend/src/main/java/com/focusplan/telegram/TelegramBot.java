package com.focusplan.telegram;

import com.focusplan.common.error.TooManyRequestsException;
import com.focusplan.common.ratelimit.RateLimit;
import com.focusplan.common.ratelimit.RateLimiter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

/**
 * Connects to Telegram after startup and handles each update once. With a public address it registers a webhook, which
 * also wakes a sleeping host; without one (local development) it polls. A bot has one or the other, so use a separate
 * bot for development: polling removes the webhook.
 */
@Component
public class TelegramBot {

    static final String WEBHOOK_PATH = "/api/v1/telegram/webhook";
    private static final Logger log = LoggerFactory.getLogger(TelegramBot.class);
    private static final int RETRY_SECONDS = 60;
    private static final Set<String> KNOWN = Set.of("start", "stop", "today", "help", "unlink");
    static final List<Map.Entry<String, String>> MENU = List.of(
            Map.entry("today", "Your tasks and focus time today"),
            Map.entry("start", "Start focusing: /start <task> <minutes>"),
            Map.entry("stop", "Finish the session"),
            Map.entry("help", "What I can do"),
            Map.entry("unlink", "Disconnect this chat"));

    private final TelegramApi api;
    private final TelegramProperties props;
    private final TelegramCommands commands;
    private final TelegramLinks links;
    private final RateLimiter rateLimiter;
    private final TaskScheduler scheduler;
    private final MeterRegistry metrics;
    private volatile String username;
    private volatile boolean stopped;
    private volatile Thread poller;

    public TelegramBot(TelegramApi api, TelegramProperties props, TelegramCommands commands, TelegramLinks links,
            RateLimiter rateLimiter, @Qualifier("taskScheduler") TaskScheduler scheduler, MeterRegistry metrics) {
        this.api = api;
        this.props = props;
        this.commands = commands;
        this.links = links;
        this.rateLimiter = rateLimiter;
        this.scheduler = scheduler;
        this.metrics = metrics;
    }

    /** Off the startup path, so a slow or unreachable Telegram never holds up the API. */
    @EventListener(ApplicationReadyEvent.class)
    void onReady() {
        if (props.enabled()) {
            scheduler.schedule(this::connect, Instant.now());
        }
    }

    @PreDestroy
    void shutDown() {
        stopped = true;
        if (poller != null) poller.interrupt();
    }

    void connect() {
        if (stopped) return;
        try {
            String name = api.username();
            api.setCommands(MENU);
            if (props.webhookBaseUrl().isEmpty()) {
                api.deleteWebhook();
                poller = Thread.ofVirtual().name("telegram-poll").start(this::poll);
            } else {
                api.setWebhook(props.webhookBaseUrl() + WEBHOOK_PATH, webhookSecret());
            }
            username = name;
            log.info("Telegram bot @{} connected ({})", name, props.webhookBaseUrl().isEmpty() ? "polling" : "webhook");
        } catch (TelegramException e) {
            if (e.badToken()) {
                log.error("Telegram rejected TELEGRAM_BOT_TOKEN; the bot stays off ({})", e.getMessage());
            } else {
                log.warn("Couldn't connect the Telegram bot, trying again in {}s: {}", RETRY_SECONDS, e.getMessage());
                scheduler.schedule(this::connect, Instant.now().plusSeconds(RETRY_SECONDS));
            }
        }
    }

    /** The bot's username once connected. */
    public Optional<String> username() {
        return Optional.ofNullable(username);
    }

    private void poll() {
        long next = 0;
        while (!stopped) {
            try {
                for (TelegramUpdate update : api.updates(next)) {
                    next = update.updateId() + 1;
                    handle(update);
                }
            } catch (TelegramException e) {
                log.warn("Polling Telegram failed: {}", e.getMessage());
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException interrupted) {
                    return;
                }
            }
        }
    }

    /** Whether a webhook call really comes from Telegram, which repeats the secret we registered. */
    boolean isFromTelegram(String secret) {
        return props.enabled() && secret != null && MessageDigest.isEqual(
                secret.getBytes(StandardCharsets.UTF_8), webhookSecret().getBytes(StandardCharsets.UTF_8));
    }

    /** Derived from the token, so there is one secret to set and every instance agrees on it. */
    String webhookSecret() {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.botToken().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal("focusplan-webhook".getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Never throws: Telegram would send the same update again and again. */
    void handle(TelegramUpdate update) {
        TelegramUpdate.Message message = update.message();
        if (message == null || message.text() == null || message.chat() == null) return;
        long chatId = message.chat().id();
        try {
            if (!links.firstTime(update.updateId())) return;
            rateLimiter.consume(RateLimit.TELEGRAM_PER_CHAT, Long.toString(chatId));
            String command = TelegramCommands.commandOf(message.text().strip());
            metrics.counter("focusplan.telegram.commands", "command", KNOWN.contains(command) ? command : "other").increment();
            // In a group everyone would see (and could change) one person's plan.
            api.send(chatId, message.chat().isPrivate() ? commands.answer(chatId, message.text())
                    : "I only work in a private chat. Message me directly.");
        } catch (TooManyRequestsException e) {
            log.debug("Ignoring a chat that sends too much");
        } catch (TelegramException e) {
            log.warn("Couldn't answer a Telegram message: {}", e.getMessage());
        } catch (RuntimeException e) {
            log.error("Telegram command failed", e);
            apologise(chatId);
        }
    }

    private void apologise(long chatId) {
        try {
            api.send(chatId, "Something went wrong on our side. Please try again in a minute.");
        } catch (TelegramException e) {
            log.warn("Couldn't answer a Telegram message: {}", e.getMessage());
        }
    }
}
