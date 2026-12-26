package com.focusplan.telegram;

import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.planner.DateRange;
import com.focusplan.planner.TaskService;
import com.focusplan.stats.StatsService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Messages the bot sends on its own. Each is claimed with one UPDATE before it is sent, so several instances never send
 * it twice, and a run that was missed (the host slept) is caught up by the next one the same evening.
 */
@Component
public class TelegramJobs {

    private static final Logger log = LoggerFactory.getLogger(TelegramJobs.class);

    private record Due(UUID userId, long chatId) {}

    private record TimeUp(UUID userId, long chatId, UUID taskId, int minutes) {}

    private final TelegramApi api;
    private final TelegramProperties props;
    private final TelegramLinks links;
    private final TaskService tasks;
    private final StatsService stats;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final MeterRegistry metrics;

    public TelegramJobs(TelegramApi api, TelegramProperties props, TelegramLinks links, TaskService tasks,
            StatsService stats, JdbcClient jdbc, Clock clock, MeterRegistry metrics) {
        this.api = api;
        this.props = props;
        this.links = links;
        this.tasks = tasks;
        this.stats = stats;
        this.jdbc = jdbc;
        this.clock = clock;
        this.metrics = metrics;
        // Start at 0: Prometheus can't see the first increase of a counter that didn't exist before.
        for (String kind : List.of("check_in", "time_up")) {
            notifications(kind, true);
            notifications(kind, false);
        }
    }

    /** The nightly check-in, from each user's chosen time until their midnight. */
    @Scheduled(cron = "${app.telegram.reminder-cron:0 */5 * * * *}", zone = "UTC")
    public int sendCheckIns() {
        if (!props.enabled()) return 0;
        int sent = 0;
        List<String> zones = jdbc.sql("""
                SELECT DISTINCT u.timezone FROM users u JOIN telegram_links l ON l.user_id = u.id WHERE l.reminders""")
                .query(String.class).list();
        for (String tz : zones) {
            ZonedDateTime local = clock.instant().atZone(ZoneId.of(tz));
            LocalDate day = local.toLocalDate();
            List<Due> due = jdbc.sql("""
                    UPDATE telegram_links l SET last_reminder_on = :day
                      FROM users u
                     WHERE u.id = l.user_id AND u.timezone = :tz AND l.reminders AND l.reminder_time <= :time
                       AND (l.last_reminder_on IS NULL OR l.last_reminder_on < :day)
                 RETURNING l.user_id, l.chat_id""")
                    .param("day", day).param("tz", tz).param("time", Time.valueOf(local.toLocalTime().withNano(0)))
                    .query((rs, n) -> new Due(rs.getObject("user_id", UUID.class), rs.getLong("chat_id")))
                    .list();
            for (Due d : due) {
                if (send("check_in", d.userId(), d.chatId(), () -> Messages.checkIn(tasks.list(d.userId(),
                        DateRange.of(day, day)), stats.today(d.userId()), stats.streak(d.userId()), props.siteUrl()))) {
                    sent++;
                } else {
                    links.retryReminder(d.userId(), day);
                }
            }
        }
        return sent;
    }

    /** Tells the chat when a session it started has run for its planned time. The session keeps running until /stop. */
    @Scheduled(cron = "${app.telegram.time-up-cron:*/20 * * * * *}", zone = "UTC")
    public int sendTimeUp() {
        if (!props.enabled()) return 0;
        List<TimeUp> due = jdbc.sql("""
                UPDATE telegram_links l SET session_id = NULL
                  FROM focus_sessions f
                 WHERE f.id = l.session_id AND f.status = 'RUNNING'
                   AND EXTRACT(EPOCH FROM (CAST(:now AS timestamptz) - f.started_at)) - f.paused_seconds >= f.planned_minutes * 60
             RETURNING l.user_id, l.chat_id, f.task_id, f.planned_minutes""")
                .param("now", Timestamp.from(clock.instant()))
                .query((rs, n) -> new TimeUp(rs.getObject("user_id", UUID.class), rs.getLong("chat_id"),
                        rs.getObject("task_id", UUID.class), rs.getInt("planned_minutes")))
                .list();
        int sent = 0;
        for (TimeUp t : due) {
            if (send("time_up", t.userId(), t.chatId(), () -> "Time's up: " + Messages.duration(t.minutes()) + " on "
                    + title(t) + ".\nSend /stop to finish, or keep going. It's still counting.")) {
                sent++;
            }
        }
        return sent;
    }

    private String title(TimeUp t) {
        try {
            return t.taskId() == null ? "your session" : Messages.shorten(tasks.get(t.userId(), t.taskId()).title());
        } catch (ResourceNotFoundException e) {
            return "your session"; // Deleted a moment ago.
        }
    }

    /** One person's failure never stops the others. */
    private boolean send(String kind, UUID userId, long chatId, Supplier<String> text) {
        boolean ok = false;
        try {
            api.send(chatId, text.get());
            ok = true;
        } catch (TelegramException e) {
            if (e.chatGone()) {
                links.unlink(userId);
            } else {
                log.warn("Couldn't send a Telegram message ({}): {}", kind, e.getMessage());
            }
        } catch (RuntimeException e) {
            log.error("Couldn't prepare a Telegram message ({})", kind, e);
        }
        notifications(kind, ok).increment();
        return ok;
    }

    private Counter notifications(String kind, boolean sent) {
        return metrics.counter("focusplan.telegram.notifications", "kind", kind, "result", sent ? "sent" : "failed");
    }

    /** Telegram gives up resending an update after a day, so older ids aren't needed. */
    @Scheduled(cron = "${app.telegram.cleanup-cron:0 41 3 * * *}", zone = "UTC")
    public void cleanUp() {
        jdbc.sql("DELETE FROM telegram_updates WHERE received_at < :cutoff")
                .param("cutoff", Timestamp.from(clock.instant().minus(Duration.ofDays(2)))).update();
        jdbc.sql("DELETE FROM telegram_link_codes WHERE expires_at < :now")
                .param("now", Timestamp.from(clock.instant())).update();
    }
}
