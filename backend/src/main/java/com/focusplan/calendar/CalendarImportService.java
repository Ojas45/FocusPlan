package com.focusplan.calendar;

import com.focusplan.calendar.CalendarDtos.ImportView;
import com.focusplan.calendar.IcsReader.Busy;
import com.focusplan.common.error.ApiException;
import com.focusplan.common.error.BadRequestException;
import com.focusplan.common.error.ConflictException;
import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.scheduling.SchedulingDtos.ScheduleRequest;
import com.focusplan.scheduling.SchedulingService;
import com.focusplan.user.UserService;
import java.net.URI;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Copies meetings from outside calendars into BUSY blocks, which the scheduler already plans around. Downloads happen
 * outside any transaction; a failed one leaves the last good copy in place.
 */
@Service
public class CalendarImportService {

    private static final Logger log = LoggerFactory.getLogger(CalendarImportService.class);
    static final int MAX_CALENDARS = 5;
    static final Duration EVERY = Duration.ofMinutes(30);
    private static final int DAYS_AHEAD = 60;
    private static final int BATCH = 20;

    private record Due(UUID id, UUID userId, String url) {}

    private final CalendarFetcher fetcher;
    private final SchedulingService scheduling;
    private final UserService users;
    private final JdbcClient jdbc;
    private final NamedParameterJdbcTemplate batch;
    private final TransactionTemplate tx;
    private final Clock clock;

    public CalendarImportService(CalendarFetcher fetcher, SchedulingService scheduling, UserService users, JdbcClient jdbc,
            NamedParameterJdbcTemplate batch, PlatformTransactionManager txManager, Clock clock) {
        this.fetcher = fetcher;
        this.scheduling = scheduling;
        this.users = users;
        this.jdbc = jdbc;
        this.batch = batch;
        this.tx = new TransactionTemplate(txManager);
        this.clock = clock;
    }

    public List<ImportView> list(UUID userId) {
        return jdbc.sql("""
                SELECT c.id, c.name, c.last_synced_at, c.last_error,
                       (SELECT COUNT(*) FROM time_blocks b WHERE b.calendar_id = c.id AND b.end_at > :now) AS upcoming
                  FROM calendar_imports c WHERE c.user_id = :userId ORDER BY c.created_at""")
                .param("userId", userId).param("now", Timestamp.from(clock.instant()))
                .query(ImportView.class).list();
    }

    /** Downloads it first, so a wrong link is refused instead of saved. */
    public ImportView add(UUID userId, String pasted) {
        URI address = CalendarSource.address(pasted);
        if (count(userId) >= MAX_CALENDARS) {
            throw new BadRequestException("You can add up to " + MAX_CALENDARS + " calendars. Remove one first.");
        }
        IcsReader.Calendar calendar = download(userId, address);
        String name = calendar.name() == null ? CalendarSource.of(address).label : calendar.name();
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        try {
            tx.executeWithoutResult(status -> {
                jdbc.sql("""
                        INSERT INTO calendar_imports (id, user_id, name, url, created_at, next_sync_at)
                        VALUES (:id, :userId, :name, :url, :now, :next)""")
                        .param("id", id).param("userId", userId)
                        .param("name", name.length() <= 100 ? name : name.substring(0, 99) + "…")
                        .param("url", address.toString()).param("now", Timestamp.from(now))
                        .param("next", Timestamp.from(now.plus(EVERY))).update();
                replaceBlocks(id, userId, calendar.busy());
            });
        } catch (DuplicateKeyException e) {
            throw new ConflictException("You've already added this calendar.");
        }
        replanIfInTheWay(userId);
        return view(userId, id);
    }

    public ImportView syncNow(UUID userId, UUID id) {
        Due due = jdbc.sql("SELECT id, user_id, url FROM calendar_imports WHERE id = :id AND user_id = :userId")
                .param("id", id).param("userId", userId).query(Due.class).optional()
                .orElseThrow(() -> new ResourceNotFoundException("Calendar not found"));
        sync(due);
        return view(userId, id);
    }

    /** Its meetings go with it. */
    public void remove(UUID userId, UUID id) {
        int removed = jdbc.sql("DELETE FROM calendar_imports WHERE id = :id AND user_id = :userId")
                .param("id", id).param("userId", userId).update();
        if (removed == 0) {
            throw new ResourceNotFoundException("Calendar not found");
        }
    }

    /** Claims what is due with one UPDATE, so several instances share the work. */
    @Scheduled(cron = "${app.calendar.sync-cron:30 * * * * *}", zone = "UTC")
    public void syncDue() {
        Instant now = clock.instant();
        List<Due> due = jdbc.sql("""
                UPDATE calendar_imports SET next_sync_at = :next
                 WHERE id IN (SELECT id FROM calendar_imports WHERE next_sync_at <= :now
                               ORDER BY next_sync_at LIMIT :limit FOR UPDATE SKIP LOCKED)
             RETURNING id, user_id, url""")
                .param("now", Timestamp.from(now)).param("next", Timestamp.from(now.plus(EVERY))).param("limit", BATCH)
                .query(Due.class).list();
        for (Due d : due) {
            try {
                sync(d);
            } catch (RuntimeException e) {
                log.error("Calendar sync failed", e);
            }
        }
    }

    private void sync(Due due) {
        try {
            IcsReader.Calendar calendar = download(due.userId(), CalendarSource.address(due.url()));
            tx.executeWithoutResult(status -> replaceBlocks(due.id(), due.userId(), calendar.busy()));
        } catch (ApiException e) {
            jdbc.sql("UPDATE calendar_imports SET last_error = :error WHERE id = :id")
                    .param("error", e.getMessage()).param("id", due.id()).update();
            return;
        }
        replanIfInTheWay(due.userId());
    }

    private IcsReader.Calendar download(UUID userId, URI address) {
        ZoneId zone = users.zoneOf(userId);
        var today = clock.instant().atZone(zone).toLocalDate();
        return IcsReader.read(fetcher.fetch(address), zone, today.atStartOfDay(zone).toInstant(),
                today.plusDays(DAYS_AHEAD).atStartOfDay(zone).toInstant());
    }

    private void replaceBlocks(UUID calendarId, UUID userId, List<Busy> busy) {
        Timestamp now = Timestamp.from(clock.instant());
        // Also takes the row lock, so two syncs don't both insert; no row = removed meanwhile.
        int found = jdbc.sql("UPDATE calendar_imports SET last_synced_at = :now, last_error = NULL WHERE id = :id")
                .param("now", now).param("id", calendarId).update();
        if (found == 0) return;
        jdbc.sql("DELETE FROM time_blocks WHERE calendar_id = :id").param("id", calendarId).update();
        batch.batchUpdate("""
                INSERT INTO time_blocks (id, user_id, title, start_at, end_at, kind, auto, calendar_id, created_at, updated_at)
                VALUES (:id, :userId, :title, :start, :end, 'BUSY', FALSE, :calendarId, :now, :now)""",
                busy.stream().map(b -> new MapSqlParameterSource().addValue("id", UUID.randomUUID())
                        .addValue("userId", userId).addValue("title", b.title())
                        .addValue("start", Timestamp.from(b.start())).addValue("end", Timestamp.from(b.end()))
                        .addValue("calendarId", calendarId).addValue("now", now)).toArray(MapSqlParameterSource[]::new));
    }

    /** A new meeting on top of time the scheduler had picked: let it pick again. Blocks the user placed stay put. */
    private void replanIfInTheWay(UUID userId) {
        boolean clash = jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM time_blocks a
                                 JOIN time_blocks m ON m.user_id = a.user_id AND m.calendar_id IS NOT NULL
                                  AND m.start_at < a.end_at AND m.end_at > a.start_at
                                WHERE a.user_id = :userId AND a.auto AND a.start_at > :now)""")
                .param("userId", userId).param("now", Timestamp.from(clock.instant())).query(Boolean.class).single();
        if (clash) {
            scheduling.schedule(userId, new ScheduleRequest(null, false));
        }
    }

    private int count(UUID userId) {
        return jdbc.sql("SELECT COUNT(*) FROM calendar_imports WHERE user_id = :userId").param("userId", userId)
                .query(Integer.class).single();
    }

    private ImportView view(UUID userId, UUID id) {
        return list(userId).stream().filter(c -> c.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Calendar not found"));
    }
}
