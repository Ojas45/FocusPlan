package com.focusplan.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.focus.FocusSessionChanged;
import com.focusplan.focus.FocusStatus;
import com.focusplan.rooms.RoomDtos.Leaderboard;
import com.focusplan.rooms.RoomDtos.LeaderboardEntry;
import com.focusplan.rooms.RoomDtos.RoomDetail;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

class LeaderboardIntegrationTests extends RoomsTestSupport {

    @Autowired JdbcClient jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired ApplicationEventPublisher events;
    @Autowired LeaderboardService leaderboards;

    private void completed(TestUser user, Instant startedAt, int seconds, String status) {
        jdbc.sql("""
                INSERT INTO focus_sessions (id, user_id, status, planned_minutes, started_at, paused_seconds, ended_at,
                                            focused_seconds, last_activity_at, created_at)
                VALUES (:id, :user, :status, 60, :start, 0, :start, :seconds, :start, :start)
                """).param("id", UUID.randomUUID()).param("user", user.id()).param("status", status)
                .param("start", Timestamp.from(startedAt)).param("seconds", seconds).update();
    }

    private Leaderboard board(TestUser viewer, UUID roomId, String week) {
        return get(viewer, "/api/v1/rooms/" + roomId + "/leaderboard" + (week == null ? "" : "?week=" + week))
                .expectStatus().isOk().expectBody(Leaderboard.class).returnResult().getResponseBody();
    }

    @Test
    void ranksMembersByCompletedFocusInTheRoomsWeek() {
        TestUser ada = newUser("Asia/Kolkata");
        TestUser bob = newUser();
        RoomDetail room = createRoom(ada, "Leaders");
        join(bob, room.inviteCode());
        ZoneId kolkata = ZoneId.of("Asia/Kolkata");
        LocalDate week = LocalDate.of(2027, 3, 1); // a Monday
        Instant mondayMorning = week.atTime(9, 0).atZone(kolkata).toInstant();

        completed(ada, mondayMorning, 50 * 60, "COMPLETED");
        completed(bob, mondayMorning, 90 * 60, "COMPLETED");
        completed(bob, mondayMorning, 600 * 60, "ABANDONED"); // never counts
        // Sunday 23:00 in Kolkata is still the previous week there, even though it's Sunday 17:30 UTC.
        completed(ada, week.minusDays(1).atTime(23, 0).atZone(kolkata).toInstant(), 999 * 60, "COMPLETED");
        // Monday 00:30 in Kolkata (Sunday 19:00 UTC) belongs to this week.
        completed(ada, week.atTime(0, 30).atZone(kolkata).toInstant(), 60 * 60, "COMPLETED");

        Leaderboard board = board(ada, room.id(), "2027-03-03"); // any day of the week works
        assertThat(board.weekStart()).isEqualTo(week);
        assertThat(board.entries()).extracting(LeaderboardEntry::userId, LeaderboardEntry::focusMinutes)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(ada.id(), 110),
                        org.assertj.core.groups.Tuple.tuple(bob.id(), 90));
        // Cached as a sorted set that expires after the week (plus a grace period).
        String key = LeaderboardService.key(room.id(), week);
        assertThat(redis.opsForZSet().score(key, bob.id().toString())).isEqualTo(90 * 60.0);
        assertThat(redis.getExpire(key)).isPositive();
    }

    @Test
    void updatesOnCompletedSessionsAndRebuildsWhenRedisLosesIt() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        RoomDetail room = createRoom(ada, "Rebuild");
        join(bob, room.inviteCode());
        LocalDate week = leaderboards.currentWeek(ZoneId.of("UTC"));
        assertThat(board(ada, room.id(), null).entries()).allMatch(e -> e.focusMinutes() == 0);

        Instant now = Instant.now();
        completed(bob, now.minusSeconds(1800), 25 * 60, "COMPLETED");
        events.publishEvent(new FocusSessionChanged(bob.id(), UUID.randomUUID(), null, FocusStatus.COMPLETED, 25,
                now.minusSeconds(1800), 25 * 60, now));
        assertThat(board(ada, room.id(), null).entries().get(0))
                .satisfies(e -> {
                    assertThat(e.userId()).isEqualTo(bob.id());
                    assertThat(e.focusMinutes()).isEqualTo(25);
                });

        redis.delete(LeaderboardService.key(room.id(), week));
        completed(ada, now.minusSeconds(600), 40 * 60, "COMPLETED"); // no event: only the rebuild can see it
        assertThat(board(bob, room.id(), null).entries()).extracting(LeaderboardEntry::focusMinutes).containsExactly(40, 25);
    }

    @Test
    void weeksStartOnMondayInTheGivenZone() {
        ZoneId kolkata = ZoneId.of("Asia/Kolkata");
        assertThat(LeaderboardService.weekStartOf(Instant.parse("2027-03-07T18:29:00Z"), kolkata))
                .isEqualTo(LocalDate.of(2027, 3, 1)); // Sunday 23:59 in Kolkata
        assertThat(LeaderboardService.weekStartOf(Instant.parse("2027-03-07T18:31:00Z"), kolkata))
                .isEqualTo(LocalDate.of(2027, 3, 8)); // Monday 00:01 in Kolkata
    }
}
