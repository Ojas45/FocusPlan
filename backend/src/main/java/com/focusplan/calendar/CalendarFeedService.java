package com.focusplan.calendar;

import biweekly.ICalVersion;
import biweekly.ICalendar;
import biweekly.component.VEvent;
import biweekly.io.text.ICalWriter;
import biweekly.property.DateEnd;
import biweekly.property.DateStart;
import biweekly.util.DateTimeComponents;
import biweekly.util.ICalDate;
import com.focusplan.planner.BlockKind;
import com.focusplan.planner.DateRange;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.PlannerDtos.TimeBlockResponse;
import com.focusplan.planner.TaskService;
import com.focusplan.planner.TaskStatus;
import com.focusplan.planner.TimeBlockService;
import com.focusplan.user.UserService;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Date;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A user's plan as a calendar that Google, Apple or Outlook can subscribe to, behind an unguessable address. */
@Service
public class CalendarFeedService {

    private static final int PAST_DAYS = 14;
    private static final int FUTURE_DAYS = 45;

    private final JdbcClient jdbc;
    private final TaskService tasks;
    private final TimeBlockService blocks;
    private final UserService users;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public CalendarFeedService(JdbcClient jdbc, TaskService tasks, TimeBlockService blocks, UserService users, Clock clock) {
        this.jdbc = jdbc;
        this.tasks = tasks;
        this.blocks = blocks;
        this.users = users;
        this.clock = clock;
    }

    /** A new secret for the address; the previous address stops working. */
    @Transactional
    public String createToken(UUID userId) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.sql("""
                INSERT INTO calendar_feeds (user_id, token_hash, created_at) VALUES (:userId, :hash, :now)
                ON CONFLICT (user_id) DO UPDATE SET token_hash = EXCLUDED.token_hash, created_at = EXCLUDED.created_at""")
                .param("userId", userId).param("hash", sha256(token)).param("now", Timestamp.from(clock.instant())).update();
        return token;
    }

    @Transactional
    public void turnOff(UUID userId) {
        jdbc.sql("DELETE FROM calendar_feeds WHERE user_id = :userId").param("userId", userId).update();
    }

    @Transactional(readOnly = true)
    public boolean isOn(UUID userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM calendar_feeds WHERE user_id = :userId)")
                .param("userId", userId).query(Boolean.class).single();
    }

    /** The calendar behind this secret, or empty if there is none. */
    @Transactional(readOnly = true)
    public Optional<String> calendar(String token) {
        return jdbc.sql("SELECT user_id FROM calendar_feeds WHERE token_hash = :hash").param("hash", sha256(token))
                .query(UUID.class).optional().map(this::write);
    }

    /**
     * Planned blocks, plus tasks that have a day but no time yet as all-day entries. Busy time stays out: it's usually in
     * that calendar already.
     */
    private String write(UUID userId) {
        Instant now = clock.instant();
        LocalDate today = now.atZone(users.zoneOf(userId)).toLocalDate();
        ICalendar calendar = new ICalendar();
        calendar.setProductId("-//FocusPlan//Plan//EN");
        calendar.setExperimentalProperty("X-WR-CALNAME", "FocusPlan");
        calendar.setExperimentalProperty("X-PUBLISHED-TTL", "PT1H");

        List<TimeBlockResponse> planned = blocks.list(userId, DateRange.of(today.minusDays(PAST_DAYS), today.plusDays(FUTURE_DAYS)))
                .stream().filter(b -> b.kind() == BlockKind.PLAN).toList();
        Set<UUID> haveTime = new HashSet<>();
        for (TimeBlockResponse b : planned) {
            VEvent event = event(calendar, "block-" + b.id(), b.title(), now);
            event.setDateStart(Date.from(b.startAt()));
            event.setDateEnd(Date.from(b.endAt()));
            if (b.taskId() != null && b.endAt().isAfter(now)) haveTime.add(b.taskId());
        }
        for (TaskResponse t : tasks.list(userId, DateRange.of(today, today.plusDays(FUTURE_DAYS)))) {
            if (t.status() != TaskStatus.TODO || haveTime.contains(t.id())) continue;
            VEvent event = event(calendar, "task-" + t.id(), t.title(), now);
            event.setDateStart(new DateStart(day(t.plannedDate())));
            event.setDateEnd(new DateEnd(day(t.plannedDate().plusDays(1))));
            event.setTransparency(true);
        }

        StringWriter out = new StringWriter();
        try (ICalWriter writer = new ICalWriter(out, ICalVersion.V2_0)) {
            writer.write(calendar);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toString();
    }

    private static VEvent event(ICalendar calendar, String id, String title, Instant now) {
        VEvent event = new VEvent();
        event.setUid(id + "@focusplan");
        event.setDateTimeStamp(Date.from(now));
        event.setSummary(title);
        calendar.addEvent(event);
        return event;
    }

    private static ICalDate day(LocalDate date) {
        return new ICalDate(new DateTimeComponents(date.getYear(), date.getMonthValue(), date.getDayOfMonth()), false);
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
