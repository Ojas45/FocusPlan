package com.focusplan.telegram;

import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.user.UserService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Which Telegram chat belongs to which user, and the one-time codes that connect them. */
@Service
public class TelegramLinks {

    /** Telegram sends "/start &lt;code&gt;" when a link is opened; the prefix keeps codes apart from task names. */
    static final String CODE_PREFIX = "link_";
    static final Duration CODE_TTL = Duration.ofMinutes(10);

    public record Link(UUID userId, long chatId, boolean reminders, LocalTime reminderTime) {}

    public record Code(String value, Instant expiresAt) {}

    private final JdbcClient jdbc;
    private final UserService users;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public TelegramLinks(JdbcClient jdbc, UserService users, Clock clock) {
        this.jdbc = jdbc;
        this.users = users;
        this.clock = clock;
    }

    /** A new code; any earlier one stops working. */
    @Transactional
    public Code createCode(UUID userId) {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String code = CODE_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = clock.instant().plus(CODE_TTL);
        jdbc.sql("""
                INSERT INTO telegram_link_codes (user_id, code_hash, expires_at) VALUES (:userId, :hash, :expiresAt)
                ON CONFLICT (user_id) DO UPDATE SET code_hash = EXCLUDED.code_hash, expires_at = EXCLUDED.expires_at""")
                .param("userId", userId).param("hash", sha256(code)).param("expiresAt", Timestamp.from(expiresAt))
                .update();
        return new Code(code, expiresAt);
    }

    /** Uses up the code and links the chat to its user, replacing any earlier link of either. */
    @Transactional
    public Optional<UUID> redeem(String code, long chatId) {
        Instant now = clock.instant();
        Optional<UUID> userId = jdbc.sql("""
                DELETE FROM telegram_link_codes WHERE code_hash = :hash AND expires_at > :now RETURNING user_id""")
                .param("hash", sha256(code)).param("now", Timestamp.from(now))
                .query(UUID.class).optional();
        userId.ifPresent(id -> {
            jdbc.sql("DELETE FROM telegram_links WHERE chat_id = :chatId AND user_id <> :userId")
                    .param("chatId", chatId).param("userId", id).update();
            jdbc.sql("""
                    INSERT INTO telegram_links (user_id, chat_id, linked_at) VALUES (:userId, :chatId, :now)
                    ON CONFLICT (user_id) DO UPDATE SET chat_id = EXCLUDED.chat_id, linked_at = EXCLUDED.linked_at""")
                    .param("userId", id).param("chatId", chatId).param("now", Timestamp.from(now)).update();
            skipTodayIfPast(id);
        });
        return userId;
    }

    @Transactional(readOnly = true)
    public Optional<Link> ofUser(UUID userId) {
        return find("user_id", userId);
    }

    @Transactional(readOnly = true)
    public Optional<Link> ofChat(long chatId) {
        return find("chat_id", chatId);
    }

    private Optional<Link> find(String column, Object value) {
        return jdbc.sql("SELECT user_id, chat_id, reminders, reminder_time FROM telegram_links WHERE " + column + " = :value")
                .param("value", value)
                .query((rs, n) -> new Link(rs.getObject("user_id", UUID.class), rs.getLong("chat_id"),
                        rs.getBoolean("reminders"), rs.getObject("reminder_time", LocalTime.class)))
                .optional();
    }

    @Transactional
    public void saveSettings(UUID userId, boolean reminders, LocalTime reminderTime) {
        int updated = jdbc.sql("UPDATE telegram_links SET reminders = :on, reminder_time = :time WHERE user_id = :userId")
                .param("on", reminders).param("time", Time.valueOf(reminderTime)).param("userId", userId).update();
        if (updated == 0) {
            throw new ResourceNotFoundException("Telegram isn't linked");
        }
        skipTodayIfPast(userId);
    }

    /** Linking or picking a time that has already passed today starts with tomorrow's check-in, not one right now. */
    private void skipTodayIfPast(UUID userId) {
        ZonedDateTime local = clock.instant().atZone(users.zoneOf(userId));
        jdbc.sql("""
                UPDATE telegram_links SET last_reminder_on = :today
                 WHERE user_id = :userId AND reminder_time <= :time""")
                .param("today", local.toLocalDate()).param("time", Time.valueOf(local.toLocalTime().withNano(0)))
                .param("userId", userId).update();
    }

    @Transactional
    public boolean unlink(UUID userId) {
        jdbc.sql("DELETE FROM telegram_link_codes WHERE user_id = :userId").param("userId", userId).update();
        return jdbc.sql("DELETE FROM telegram_links WHERE user_id = :userId").param("userId", userId).update() > 0;
    }

    /** Remembers a session started from the chat, to say when its planned time is up. */
    @Transactional
    public void trackSession(UUID userId, UUID sessionId) {
        jdbc.sql("UPDATE telegram_links SET session_id = :sessionId WHERE user_id = :userId")
                .param("sessionId", sessionId).param("userId", userId).update();
    }

    /** Marks {@code day}'s check-in as not sent, so the next run tries again. */
    @Transactional
    public void retryReminder(UUID userId, LocalDate day) {
        jdbc.sql("UPDATE telegram_links SET last_reminder_on = NULL WHERE user_id = :userId AND last_reminder_on = :day")
                .param("userId", userId).param("day", day).update();
    }

    /** False if this update was already handled. */
    @Transactional
    public boolean firstTime(long updateId) {
        return jdbc.sql("INSERT INTO telegram_updates (update_id, received_at) VALUES (:id, :now) ON CONFLICT DO NOTHING")
                .param("id", updateId).param("now", Timestamp.from(clock.instant())).update() == 1;
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
