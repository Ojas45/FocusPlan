package com.focusplan.telegram;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.focusplan.common.error.ServiceUnavailableException;
import com.focusplan.common.error.UnauthorizedException;
import com.focusplan.common.ratelimit.RateLimit;
import com.focusplan.common.ratelimit.RateLimiter;
import com.focusplan.common.security.CurrentUserId;
import com.focusplan.telegram.TelegramLinks.Code;
import com.focusplan.telegram.TelegramLinks.Link;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/telegram")
public class TelegramController {

    /** {@code available} is false while the server has no working bot. The reminder fields are absent until linked. */
    public record StatusResponse(boolean available, String botUsername, boolean linked, Boolean reminders,
            @JsonFormat(pattern = "HH:mm") LocalTime reminderTime) {}

    public record LinkResponse(String url, Instant expiresAt) {}

    public record SettingsRequest(@NotNull Boolean reminders,
            @NotNull @JsonFormat(pattern = "HH:mm") LocalTime reminderTime) {}

    private final TelegramBot bot;
    private final TelegramLinks links;
    private final RateLimiter rateLimiter;

    public TelegramController(TelegramBot bot, TelegramLinks links, RateLimiter rateLimiter) {
        this.bot = bot;
        this.links = links;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping
    public StatusResponse status(@CurrentUserId UUID userId) {
        Optional<Link> link = links.ofUser(userId);
        return new StatusResponse(bot.username().isPresent(), bot.username().orElse(null), link.isPresent(),
                link.map(Link::reminders).orElse(null), link.map(Link::reminderTime).orElse(null));
    }

    /** A one-time t.me link; opening it and pressing Start connects that chat to this account. */
    @PostMapping("/link")
    public LinkResponse link(@CurrentUserId UUID userId) {
        String username = bot.username()
                .orElseThrow(() -> new ServiceUnavailableException("The Telegram bot isn't available right now"));
        rateLimiter.consume(RateLimit.TELEGRAM_LINK_PER_USER, userId.toString());
        Code code = links.createCode(userId);
        return new LinkResponse("https://t.me/" + username + "?start=" + code.value(), code.expiresAt());
    }

    @PutMapping("/settings")
    public StatusResponse saveSettings(@CurrentUserId UUID userId, @Valid @RequestBody SettingsRequest request) {
        links.saveSettings(userId, request.reminders(), request.reminderTime().truncatedTo(ChronoUnit.MINUTES));
        return status(userId);
    }

    @DeleteMapping("/link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlink(@CurrentUserId UUID userId) {
        links.unlink(userId);
    }

    /** Called by Telegram, not by our users: public, but only with the secret we registered. */
    @PostMapping("/webhook")
    public void webhook(@RequestHeader(name = "X-Telegram-Bot-Api-Secret-Token", required = false) String secret,
            @RequestBody TelegramUpdate update) {
        if (!bot.isFromTelegram(secret)) {
            throw new UnauthorizedException("Not from Telegram");
        }
        bot.handle(update);
    }
}
