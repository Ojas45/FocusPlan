package com.focusplan.scheduling;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.PlannerDtos.TimeBlockResponse;
import com.focusplan.scheduling.SchedulingDtos.PlacedBlock;
import com.focusplan.scheduling.SchedulingDtos.ScheduleResult;
import com.focusplan.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Full-app tests in UTC. Tasks are dated tomorrow, so placements don't depend on what time the tests run at.
 */
class SchedulingIntegrationTests extends IntegrationTest {

    private static final ParameterizedTypeReference<List<TimeBlockResponse>> BLOCKS = new ParameterizedTypeReference<>() {};

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MissedTaskJob missedTaskJob;

    private final LocalDate tomorrow = LocalDate.now(ZoneOffset.UTC).plusDays(1);

    private Instant at(LocalDate day, int hour) {
        return day.atTime(hour, 0).toInstant(ZoneOffset.UTC);
    }

    private TaskResponse task(TestUser user, String title, int minutes, String priority) {
        Map<String, Object> body = new HashMap<>(Map.of("title", title, "plannedDate", tomorrow.toString(),
                "estimatedMinutes", minutes, "priority", priority));
        return post(user, "/api/v1/tasks", body).expectStatus().isCreated()
                .expectBody(TaskResponse.class).returnResult().getResponseBody();
    }

    private TimeBlockResponse block(TestUser user, String title, Instant start, Instant end, String kind) {
        return post(user, "/api/v1/time-blocks", Map.of("title", title, "startAt", start.toString(),
                "endAt", end.toString(), "kind", kind)).expectStatus().isCreated()
                .expectBody(TimeBlockResponse.class).returnResult().getResponseBody();
    }

    private ScheduleResult schedule(TestUser user, boolean dryRun) {
        return post(user, "/api/v1/schedule/auto", Map.of("days", 3, "dryRun", dryRun))
                .expectStatus().isOk().expectBody(ScheduleResult.class).returnResult().getResponseBody();
    }

    private List<TimeBlockResponse> blocks(TestUser user) {
        return get(user, "/api/v1/time-blocks?from=" + tomorrow.minusDays(1) + "&to=" + tomorrow.plusDays(3))
                .expectStatus().isOk().expectBody(BLOCKS).returnResult().getResponseBody();
    }

    @Test
    void settingsHaveDefaultsAndAreValidated() {
        TestUser ada = newUser();
        get(ada, "/api/v1/planner-settings").expectStatus().isOk().expectBody()
                .jsonPath("$.dailyFocusLimitMinutes").isEqualTo(240)
                .jsonPath("$.workStart").isEqualTo("09:00")
                .jsonPath("$.weeklyReview").isEqualTo(false);

        put(ada, "/api/v1/planner-settings", Map.of("dailyFocusLimitMinutes", 180, "workStart", "08:30",
                "workEnd", "17:00", "weeklyReview", true)).expectStatus().isOk().expectBody()
                .jsonPath("$.workStart").isEqualTo("08:30");
        get(ada, "/api/v1/planner-settings").expectStatus().isOk().expectBody()
                .jsonPath("$.dailyFocusLimitMinutes").isEqualTo(180).jsonPath("$.weeklyReview").isEqualTo(true);

        put(ada, "/api/v1/planner-settings", Map.of("dailyFocusLimitMinutes", 180, "workStart", "17:00",
                "workEnd", "09:00", "weeklyReview", true)).expectStatus().isBadRequest();
        put(ada, "/api/v1/planner-settings", Map.of("dailyFocusLimitMinutes", 5, "workStart", "09:00",
                "workEnd", "17:00", "weeklyReview", true)).expectStatus().isBadRequest();
    }

    @Test
    void tasksArePlacedAroundBusyTimeByPriority() {
        TestUser ada = newUser();
        TaskResponse low = task(ada, "Tidy notes", 30, "LOW");
        TaskResponse high = task(ada, "Write report", 60, "HIGH");
        block(ada, "Lecture", at(tomorrow, 9), at(tomorrow, 10), "BUSY");

        ScheduleResult preview = schedule(ada, true);
        assertThat(preview.applied()).isFalse();
        assertThat(preview.blocks()).extracting(PlacedBlock::taskId).containsExactly(high.id(), low.id());
        assertThat(preview.blocks().getFirst().startAt()).isEqualTo(at(tomorrow, 10));
        assertThat(preview.blocks().get(1).startAt()).isEqualTo(at(tomorrow, 11));
        assertThat(blocks(ada)).as("a preview saves nothing").hasSize(1);

        ScheduleResult applied = schedule(ada, false);
        assertThat(applied.blocks()).isEqualTo(preview.blocks());
        assertThat(blocks(ada)).filteredOn(TimeBlockResponse::auto).hasSize(2)
                .allSatisfy(b -> assertThat(b.kind()).hasToString("PLAN"));

        ScheduleResult again = schedule(ada, false);
        assertThat(again.removedBlocks()).as("a second run replaces its own blocks").isEqualTo(2);
        assertThat(again.blocks()).isEqualTo(applied.blocks());
        assertThat(blocks(ada)).hasSize(3);
    }

    @Test
    void blocksTheUserMadeOrEditedStay() {
        TestUser ada = newUser();
        TaskResponse report = task(ada, "Write report", 60, "HIGH");
        TaskResponse email = task(ada, "Email tutor", 15, "LOW");
        block(ada, "Report", at(tomorrow, 14), at(tomorrow, 15), "PLAN");
        // Link the manual block to the report task.
        TimeBlockResponse manual = blocks(ada).getFirst();
        put(ada, "/api/v1/time-blocks/" + manual.id(), Map.of("title", "Report", "startAt", manual.startAt().toString(),
                "endAt", manual.endAt().toString(), "taskId", report.id())).expectStatus().isOk();

        ScheduleResult result = schedule(ada, false);
        assertThat(result.blocks()).as("the report already has time").extracting(PlacedBlock::taskId)
                .containsExactly(email.id());

        TimeBlockResponse auto = blocks(ada).stream().filter(TimeBlockResponse::auto).findFirst().orElseThrow();
        put(ada, "/api/v1/time-blocks/" + auto.id(), Map.of("title", "Email tutor",
                "startAt", at(tomorrow, 16).toString(), "endAt", at(tomorrow, 16).plusSeconds(900).toString(),
                "taskId", email.id())).expectStatus().isOk().expectBody().jsonPath("$.auto").isEqualTo(false);

        assertThat(schedule(ada, false).blocks()).as("an edited block is the user's now").isEmpty();
        assertThat(blocks(ada)).hasSize(2);
    }

    @Test
    void aMissedTaskIsRescheduled() {
        TestUser ada = newUser();
        TaskResponse report = task(ada, "Write report", 60, "HIGH");
        Instant start = Instant.now().minus(3, ChronoUnit.HOURS);
        UUID missed = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO time_blocks (id, user_id, task_id, title, start_at, end_at, kind, auto, created_at, updated_at)
                VALUES (:id, :user, :task, 'Write report', :start, :end, 'PLAN', TRUE, :start, :start)""")
                .param("id", missed).param("user", ada.id()).param("task", report.id())
                .param("start", Timestamp.from(start)).param("end", Timestamp.from(start.plusSeconds(3600)))
                .update();

        missedTaskJob.rescheduleMissed();

        List<UUID> autoBlocks = jdbc.sql("SELECT id FROM time_blocks WHERE user_id = :user AND auto")
                .param("user", ada.id()).query(UUID.class).list();
        assertThat(autoBlocks).hasSize(1).doesNotContain(missed);
        Instant newStart = jdbc.sql("SELECT start_at FROM time_blocks WHERE user_id = :user AND auto")
                .param("user", ada.id()).query(Timestamp.class).single().toInstant();
        assertThat(newStart).isAfter(Instant.now());

        missedTaskJob.rescheduleMissed();
        assertThat(jdbc.sql("SELECT id FROM time_blocks WHERE user_id = :user AND auto").param("user", ada.id())
                .query(UUID.class).list()).as("nothing missed any more, so nothing changes").isEqualTo(autoBlocks);
    }

    @Test
    void aTaskBlockMustBeAPlanBlock() {
        TestUser ada = newUser();
        TaskResponse report = task(ada, "Write report", 60, "HIGH");
        post(ada, "/api/v1/time-blocks", Map.of("title", "x", "startAt", at(tomorrow, 9).toString(),
                "endAt", at(tomorrow, 10).toString(), "kind", "BUSY", "taskId", report.id()))
                .expectStatus().isBadRequest();
    }

    @Test
    void schedulingNeedsLoginAndValidDays() {
        rest.post().uri("/api/v1/schedule/auto").exchange().expectStatus().isUnauthorized();
        TestUser ada = newUser();
        post(ada, "/api/v1/schedule/auto", Map.of("days", 30)).expectStatus().isBadRequest();
    }
}
