package com.focusplan.stats;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.focus.FocusService;
import com.focusplan.focus.FocusSession;
import com.focusplan.focus.FocusSessionRepository;
import com.focusplan.planner.PlannerDtos.GoalRequest;
import com.focusplan.planner.PlannerDtos.TaskRequest;
import com.focusplan.planner.PlannerDtos.TimeBlockRequest;
import com.focusplan.planner.GoalService;
import com.focusplan.planner.TaskService;
import com.focusplan.planner.TimeBlockService;
import com.focusplan.stats.StatsDtos.DayFocus;
import com.focusplan.stats.StatsDtos.GoalFocus;
import com.focusplan.stats.StatsDtos.StreakStats;
import com.focusplan.stats.StatsDtos.TodayStats;
import com.focusplan.stats.StatsDtos.WeekStats;
import com.focusplan.support.IntegrationTest;
import com.focusplan.user.UserService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class StatsIntegrationTests extends IntegrationTest {

    @Autowired JdbcClient jdbc;
    @Autowired UserService users;
    @Autowired FocusService focus;
    @Autowired FocusSessionRepository sessions;
    @Autowired GoalService goals;
    @Autowired TaskService tasks;
    @Autowired TimeBlockService blocks;

    private StatsService statsAt(String instant) {
        return new StatsService(jdbc, users, focus, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    /** A completed session of {@code minutes} starting at {@code start}. */
    private void focused(TestUser user, UUID taskId, String start, int minutes) {
        Instant s = Instant.parse(start);
        FocusSession session = new FocusSession(user.id(), taskId, null, s);
        session.end(s.plus(Duration.ofMinutes(minutes)));
        sessions.save(session);
    }

    private void abandoned(TestUser user, String start) {
        Instant s = Instant.parse(start);
        FocusSession session = new FocusSession(user.id(), null, null, s);
        session.abandon(s.plus(Duration.ofHours(4)));
        sessions.save(session);
    }

    @Test
    void todayComparesPlannedAndActualInTheUsersTimeZone() {
        TestUser ada = newUser("Asia/Kolkata"); // UTC+05:30, so 2027-03-02 local = 2027-03-01T18:30Z .. 2027-03-02T18:30Z
        LocalDate march2 = LocalDate.parse("2027-03-02");
        UUID write = tasks.create(ada.id(), new TaskRequest("Write", null, march2, 60, null, null)).id();
        UUID review = tasks.create(ada.id(), new TaskRequest("Review", null, march2, 30, null, null)).id();
        UUID skip = tasks.create(ada.id(), new TaskRequest("Skip me", null, march2, 45, null, null)).id();
        tasks.create(ada.id(), new TaskRequest("Tomorrow", null, march2.plusDays(1), 90, null, null));
        tasks.complete(ada.id(), review);
        tasks.skip(ada.id(), skip);
        blocks.create(ada.id(), new TimeBlockRequest("Deep work", Instant.parse("2027-03-02T03:30:00Z"),
                Instant.parse("2027-03-02T05:30:00Z"), write));

        focused(ada, write, "2027-03-01T19:00:00Z", 40);  // 00:30 local on March 2: counts
        focused(ada, review, "2027-03-02T09:00:00Z", 25); // counts
        focused(ada, null, "2027-03-01T17:00:00Z", 50);   // 22:30 local on March 1: doesn't
        abandoned(ada, "2027-03-02T10:00:00Z");           // never counts

        TodayStats today = statsAt("2027-03-02T12:00:00Z").today(ada.id());
        assertThat(today.date()).isEqualTo(march2);
        assertThat(today.plannedMinutes()).isEqualTo(90);
        assertThat(today.scheduledMinutes()).isEqualTo(120);
        assertThat(today.focusMinutes()).isEqualTo(65);
        assertThat(today.sessionsCompleted()).isEqualTo(2);
        assertThat(today.tasksDone()).isEqualTo(1);
        assertThat(today.tasksTotal()).isEqualTo(2);
    }

    @Test
    void weekGroupsFocusByDayAndGoal() {
        TestUser ada = newUser("UTC");
        UUID ship = goals.create(ada.id(), new GoalRequest("Ship v1", "petrol", null)).id();
        UUID learn = goals.create(ada.id(), new GoalRequest("Learn Go", "sage", null)).id();
        LocalDate monday = LocalDate.parse("2027-03-01");
        UUID shipTask = tasks.create(ada.id(), new TaskRequest("Build", null, monday, null, ship, null)).id();
        UUID learnTask = tasks.create(ada.id(), new TaskRequest("Read", null, monday, null, learn, null)).id();
        UUID looseTask = tasks.create(ada.id(), new TaskRequest("Inbox", null, monday, null, null, null)).id();

        focused(ada, shipTask, "2027-03-01T09:00:00Z", 50);
        focused(ada, shipTask, "2027-03-03T09:00:00Z", 30);
        focused(ada, learnTask, "2027-03-03T14:00:00Z", 25);
        focused(ada, looseTask, "2027-03-07T20:00:00Z", 15);
        focused(ada, null, "2027-03-07T21:00:00Z", 10);
        focused(ada, shipTask, "2027-03-08T09:00:00Z", 99); // next week

        WeekStats week = statsAt("2027-03-04T12:00:00Z").week(ada.id(), null);
        assertThat(week.start()).isEqualTo(monday);
        assertThat(week.end()).isEqualTo(LocalDate.parse("2027-03-07"));
        assertThat(week.days()).extracting(DayFocus::focusMinutes).containsExactly(50, 0, 55, 0, 0, 0, 25);
        assertThat(week.totalMinutes()).isEqualTo(130);
        assertThat(week.goals()).extracting(GoalFocus::title, GoalFocus::focusMinutes)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Ship v1", 80),
                        org.assertj.core.groups.Tuple.tuple("Learn Go", 25),
                        org.assertj.core.groups.Tuple.tuple(null, 25)); // "no goal" sorts last on a tie
    }

    @Test
    void streaksCountDaysWithAtLeastTwentyFiveMinutes() {
        TestUser ada = newUser("UTC");
        // Longest run: Feb 1–4 (4 days).
        focused(ada, null, "2027-02-01T09:00:00Z", 25);
        focused(ada, null, "2027-02-02T09:00:00Z", 30);
        focused(ada, null, "2027-02-03T09:00:00Z", 15); // two short sessions on one day add up
        focused(ada, null, "2027-02-03T15:00:00Z", 10);
        focused(ada, null, "2027-02-04T09:00:00Z", 60);
        // Feb 5: only 24 minutes, breaks the run.
        focused(ada, null, "2027-02-05T09:00:00Z", 24);
        // Current run: Mar 1–2.
        focused(ada, null, "2027-03-01T09:00:00Z", 25);
        focused(ada, null, "2027-03-02T09:00:00Z", 45);

        StreakStats onMarch2 = statsAt("2027-03-02T20:00:00Z").streak(ada.id());
        assertThat(onMarch2.longest()).isEqualTo(4);
        assertThat(onMarch2.current()).isEqualTo(2);
        assertThat(onMarch2.todayCounts()).isTrue();

        // Next day, nothing yet: the streak is still alive until the day ends.
        StreakStats onMarch3 = statsAt("2027-03-03T08:00:00Z").streak(ada.id());
        assertThat(onMarch3.current()).isEqualTo(2);
        assertThat(onMarch3.todayCounts()).isFalse();

        // A whole day missed: the streak is broken.
        assertThat(statsAt("2027-03-04T08:00:00Z").streak(ada.id()).current()).isZero();

        // A brand-new user has nothing.
        StreakStats fresh = statsAt("2027-03-04T08:00:00Z").streak(newUser().id());
        assertThat(fresh.current()).isZero();
        assertThat(fresh.longest()).isZero();
    }

    @Test
    void endpointsAnswerOverHttp() {
        TestUser ada = newUser();
        get(ada, "/api/v1/stats/today").expectStatus().isOk().expectBody().jsonPath("$.focusMinutes").isEqualTo(0);
        get(ada, "/api/v1/stats/week?start=2027-03-01").expectStatus().isOk()
                .expectBody().jsonPath("$.days.length()").isEqualTo(7);
        get(ada, "/api/v1/stats/streak").expectStatus().isOk()
                .expectBody().jsonPath("$.thresholdMinutes").isEqualTo(25);
        rest.get().uri("/api/v1/stats/today").exchange().expectStatus().isUnauthorized();
    }
}
