package com.focusplan.common.ratelimit;

import java.time.Duration;

/** At most {@code max} events per {@code window} for one key (an IP, an email, a user id...). */
public record RateLimit(String name, int max, Duration window) {

    /** Per client IP. Best effort: behind a proxy the IP comes from X-Forwarded-For, which clients can vary. */
    public static final RateLimit LOGIN_PER_IP = new RateLimit("login-ip", 30, Duration.ofMinutes(10));
    /** Failed logins per account. Keyed by email, so changing IPs doesn't help a password guesser. */
    public static final RateLimit LOGIN_FAILURES_PER_EMAIL = new RateLimit("login-email", 5, Duration.ofMinutes(15));
    public static final RateLimit SIGNUP_PER_IP = new RateLimit("signup-ip", 10, Duration.ofHours(1));
    /** Across everyone: caps mass account creation even if IPs are spoofed. */
    public static final RateLimit SIGNUP_GLOBAL = new RateLimit("signup-all", 300, Duration.ofHours(1));
    public static final RateLimit REFRESH_PER_IP = new RateLimit("refresh-ip", 120, Duration.ofMinutes(10));
    public static final RateLimit LOGOUT_PER_IP = new RateLimit("logout-ip", 60, Duration.ofMinutes(10));
    /** New Telegram link codes, per user. */
    public static final RateLimit TELEGRAM_LINK_PER_USER = new RateLimit("telegram-link", 20, Duration.ofHours(1));
    /** Messages to the bot, per chat; more than this are ignored. */
    public static final RateLimit TELEGRAM_PER_CHAT = new RateLimit("telegram-chat", 30, Duration.ofMinutes(1));
    /** Adding a calendar or syncing it by hand, per user: each one downloads a file. */
    public static final RateLimit CALENDAR_SYNC_PER_USER = new RateLimit("calendar-sync", 30, Duration.ofHours(1));
    /** Reading calendar feeds. Generous: one Google address may fetch for many people. */
    public static final RateLimit CALENDAR_FEED_PER_IP = new RateLimit("calendar-feed-ip", 600, Duration.ofMinutes(10));
    /** Invite-code attempts per user, so codes can't be guessed by brute force. */
    public static final RateLimit JOIN_ROOM_PER_USER = new RateLimit("join-room", 20, Duration.ofHours(1));
    public static final RateLimit FEEDBACK_PER_USER = new RateLimit("feedback", 10, Duration.ofHours(1));
    /** Password checks when deleting an account, per user. */
    public static final RateLimit DELETE_ACCOUNT_PER_USER = new RateLimit("delete-account", 5, Duration.ofMinutes(15));
}
