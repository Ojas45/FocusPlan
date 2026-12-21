package com.focusplan.progress;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.events.EventOutbox;
import com.focusplan.events.EventType;
import com.focusplan.events.OutboxRelay;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.RolloverService;
import com.focusplan.progress.ProgressDtos.FeedItem;
import com.focusplan.progress.ProgressDtos.FeedResponse;
import com.focusplan.progress.ProgressDtos.HeatmapResponse;
import com.focusplan.progress.ProgressDtos.ProgressResponse;
import com.focusplan.support.IntegrationTest;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/** The whole event path with the direct transport: action -> outbox -> relay -> consumers -> read models. */
class ProgressIntegrationTests extends IntegrationTest {

    @Autowired OutboxRelay relay;
    @Autowired EventOutbox outbox;
    @Autowired RolloverService rollover;
    @Autowired JdbcClient jdbc;
    @Autowired TransactionTemplate tx;

    private ProgressResponse progress(TestUser user) {
        return get(user, "/api/v1/progress").expectStatus().isOk().expectBody(ProgressResponse.class)
                .returnResult().getResponseBody();
    }

    private List<FeedItem> feed(TestUser user) {
        return get(user, "/api/v1/progress/feed?limit=50").expectStatus().isOk().expectBody(FeedResponse.class)
                .returnResult().getResponseBody().items();
    }

    private TaskResponse newTask(TestUser user, String title, LocalDate date) {
        return post(user, "/api/v1/tasks", Map.of("title", title, "plannedDate", date.toString())).expectStatus().isCreated()
                .expectBody(TaskResponse.class).returnResult().getResponseBody();
    }

    private void sessionEvent(TestUser user, int minutes, LocalDate day) {
        tx.executeWithoutResult(s -> outbox.append(EventType.SESSION_COMPLETED, user.id(), Map.of(
                "sessionId", UUID.randomUUID(), "focusedSeconds", minutes * 60, "day", day.toString())));
    }

    private boolean earned(ProgressResponse p, Badge badge) {
        return p.badges().stream().anyMatch(b -> b.id().equals(badge.name()) && b.earnedAt() != null);
    }

    @Test
    void completingATaskAndASessionEarnsXpBadgesAndFeedEntries() {
        TestUser user = newUser();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        TaskResponse task = newTask(user, "Write the report", today);
        post(user, "/api/v1/tasks/" + task.id() + "/complete", null).expectStatus().isOk();
        UUID session = UUID.fromString(post(user, "/api/v1/focus/sessions", Map.of("taskId", task.id()))
                .expectStatus().isCreated().expectBody(Map.class).returnResult().getResponseBody().get("id").toString());
        post(user, "/api/v1/focus/sessions/" + session + "/end", null).expectStatus().isOk();

        // Nothing changes until the relay runs: the read models follow the events.
        assertThat(progress(user).xp()).isZero();
        relay.relayPending();

        ProgressResponse p = progress(user);
        assertThat(p.xp()).isEqualTo(XpRules.TASK);
        assertThat(p.totals().tasksCompleted()).isEqualTo(1);
        assertThat(p.totals().sessions()).isEqualTo(1);
        assertThat(earned(p, Badge.FIRST_TASK)).isTrue();
        assertThat(earned(p, Badge.FIRST_FOCUS)).isTrue();
        assertThat(feed(user)).extracting(FeedItem::kind)
                .contains("TASK_COMPLETED", "SESSION_COMPLETED", "BADGE_EARNED");
        assertThat(feed(user)).filteredOn(i -> i.kind().equals("TASK_COMPLETED"))
                .extracting(FeedItem::taskTitle).containsExactly("Write the report");
    }

    @Test
    void redeliveredEventsAndRecompletedTasksDontCountTwice() {
        TestUser user = newUser();
        TaskResponse task = newTask(user, "Once only", LocalDate.now(ZoneOffset.UTC));
        post(user, "/api/v1/tasks/" + task.id() + "/complete", null).expectStatus().isOk();
        relay.relayPending();
        int feedSize = feed(user).size();

        // Redeliver everything this user has (as Kafka might after a crash), and complete the task again.
        jdbc.sql("UPDATE outbox_events SET published_at = NULL WHERE user_id = :id").param("id", user.id()).update();
        post(user, "/api/v1/tasks/" + task.id() + "/reopen", null).expectStatus().isOk();
        post(user, "/api/v1/tasks/" + task.id() + "/complete", null).expectStatus().isOk();
        relay.relayPending();

        ProgressResponse p = progress(user);
        assertThat(p.xp()).isEqualTo(XpRules.TASK);
        assertThat(p.totals().tasksCompleted()).isEqualTo(1);
        assertThat(feed(user)).hasSize(feedSize + 1); // only the second completion is new
    }

    @Test
    void aQualifyingDayStartsAStreakAndLevelsUpAndShowsOnTheHeatmap() {
        TestUser user = newUser();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        sessionEvent(user, 90, today);
        sessionEvent(user, 30, today);
        relay.relayPending();

        ProgressResponse p = progress(user);
        assertThat(p.xp()).isEqualTo(90 + 30 + XpRules.STREAK_DAY); // the day bonus is paid once
        assertThat(p.level()).isEqualTo(2);
        assertThat(p.streak().current()).isEqualTo(1);
        assertThat(p.streak().todayCounts()).isTrue();
        assertThat(feed(user)).filteredOn(i -> i.kind().equals("LEVEL_UP")).extracting(FeedItem::level)
                .containsExactly(2);

        HeatmapResponse heatmap = get(user, "/api/v1/progress/heatmap?year=" + today.getYear()).expectStatus().isOk()
                .expectBody(HeatmapResponse.class).returnResult().getResponseBody();
        assertThat(heatmap.days()).singleElement().satisfies(d -> {
            assertThat(d.date()).isEqualTo(today);
            assertThat(d.focusMinutes()).isEqualTo(120);
            assertThat(d.sessions()).isEqualTo(2);
        });
        assertThat(heatmap.totalMinutes()).isEqualTo(120);
    }

    @Test
    void rollingOverAnUnfinishedTaskRecordsOneMissedTaskPerDay() {
        TestUser user = newUser();
        LocalDate yesterday = LocalDate.now(ZoneOffset.UTC).minusDays(1);
        newTask(user, "Left over", yesterday);

        rollover.rollOverAll();
        rollover.rollOverAll(); // a second run (or instance) records nothing new
        relay.relayPending();

        assertThat(feed(user)).filteredOn(i -> i.kind().equals("TASK_MISSED")).singleElement().satisfies(i -> {
            assertThat(i.taskTitle()).isEqualTo("Left over");
            assertThat(i.date()).isEqualTo(yesterday);
        });
        int missed = jdbc.sql("SELECT tasks_missed FROM user_daily_stats WHERE user_id = :id AND day = :day")
                .param("id", user.id()).param("day", yesterday).query(Integer.class).single();
        assertThat(missed).isEqualTo(1);
    }

    @Test
    void progressNeedsALoginAndTheHeatmapYearIsChecked() {
        rest.get().uri("/api/v1/progress").exchange().expectStatus().isUnauthorized();
        get(newUser(), "/api/v1/progress/heatmap?year=1900").expectStatus().isBadRequest();
    }

    @Test
    void eventsForADeletedAccountAreSkipped() {
        TestUser user = newUser();
        TaskResponse task = newTask(user, "Gone soon", LocalDate.now(ZoneOffset.UTC));
        post(user, "/api/v1/tasks/" + task.id() + "/complete", null).expectStatus().isOk();
        jdbc.sql("DELETE FROM users WHERE id = :id").param("id", user.id()).update();

        relay.relayPending();

        int pending = jdbc.sql("SELECT COUNT(*) FROM outbox_events WHERE user_id = :id AND published_at IS NULL")
                .param("id", user.id()).query(Integer.class).single();
        assertThat(pending).isZero();
    }
}
