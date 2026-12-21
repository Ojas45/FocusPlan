package com.focusplan.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.focusplan.ai.AiDtos.BreakdownProposal;
import com.focusplan.ai.AiDtos.ConfirmBreakdownResponse;
import com.focusplan.ai.WeeklyReviewDtos.ReviewView;
import com.focusplan.ai.WeeklyReviewDtos.Status;
import com.focusplan.planner.PlannerDtos.GoalResponse;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.TaskPriority;
import com.focusplan.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@TestPropertySource(properties = "app.ai.daily-limit=3")
class AiIntegrationTests extends IntegrationTest {

    @MockitoBean
    LlmClient llm;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    WeeklyReviewService reviews;

    private final LocalDate today = LocalDate.now(ZoneOffset.UTC);

    @BeforeEach
    void providerIsUp() {
        reset(llm);
        when(llm.isAvailable()).thenReturn(true);
    }

    private String answer(Object... tasks) {
        StringBuilder json = new StringBuilder("{\"tasks\":[");
        for (int i = 0; i < tasks.length; i += 4) {
            if (i > 0) json.append(',');
            json.append("{\"title\":\"").append(tasks[i]).append("\",\"est_minutes\":").append(tasks[i + 1])
                    .append(",\"priority\":\"").append(tasks[i + 2]).append("\",\"suggested_date\":\"")
                    .append(tasks[i + 3]).append("\"}");
        }
        return json.append("]}").toString();
    }

    private String validAnswer() {
        return answer("Outline the essay", 45, "HIGH", today, "Write the draft", 120, "MEDIUM", today.plusDays(2));
    }

    private Map<String, Object> breakdownBody(Object goalId) {
        var body = new java.util.HashMap<String, Object>(Map.of("goal", "Finish the history essay",
                "details", "2000 words, sources already collected", "deadline", today.plusDays(5).toString()));
        if (goalId != null) body.put("goalId", goalId);
        return body;
    }

    @Test
    void aBreakdownIsProposedThenSavedOnlyWhenConfirmed() {
        TestUser ada = newUser();
        GoalResponse goal = post(ada, "/api/v1/goals", Map.of("title", "History", "color", "ochre"))
                .expectStatus().isCreated().expectBody(GoalResponse.class).returnResult().getResponseBody();
        when(llm.generateJson(any())).thenReturn(validAnswer());

        BreakdownProposal proposal = post(ada, "/api/v1/ai/breakdown", breakdownBody(goal.id()))
                .expectStatus().isOk().expectBody(BreakdownProposal.class).returnResult().getResponseBody();
        assertThat(proposal.tasks()).extracting(AiDtos.ProposedTask::title)
                .containsExactly("Outline the essay", "Write the draft");
        assertThat(proposal.tasks().getFirst().priority()).isEqualTo(TaskPriority.HIGH);
        assertThat(proposal.tasks().getFirst().adjustedMinutes()).as("no history yet").isEqualTo(45);
        assertThat(proposal.aiRequestsLeftToday()).isEqualTo(2);

        ArgumentCaptor<LlmRequest> sent = ArgumentCaptor.forClass(LlmRequest.class);
        verify(llm).generateJson(sent.capture());
        assertThat(sent.getValue().prompt()).contains("<goal>\nFinish the history essay\n</goal>")
                .contains("Today is").doesNotContain(ada.email());

        List<TaskResponse> before = get(ada, "/api/v1/tasks?from=" + today + "&to=" + today.plusDays(5))
                .expectStatus().isOk().expectBody(new ParameterizedTypeReference<List<TaskResponse>>() {})
                .returnResult().getResponseBody();
        assertThat(before).as("nothing saved before confirming").isEmpty();

        ConfirmBreakdownResponse saved = post(ada, "/api/v1/ai/breakdown/confirm", Map.of(
                "goalId", goal.id(), "deadline", today.plusDays(5).toString(),
                "tasks", List.of(Map.of("title", "Outline the essay (edited)", "estimatedMinutes", 60,
                        "priority", "HIGH", "plannedDate", today.toString()))))
                .expectStatus().isCreated().expectBody(ConfirmBreakdownResponse.class).returnResult().getResponseBody();
        assertThat(saved.tasks()).singleElement().satisfies(t -> {
            assertThat(t.title()).isEqualTo("Outline the essay (edited)");
            assertThat(t.priority()).isEqualTo(TaskPriority.HIGH);
            assertThat(t.deadline()).isEqualTo(today.plusDays(5));
            assertThat(t.goalId()).isEqualTo(goal.id());
            assertThat(t.estimatedMinutes()).isEqualTo(60);
        });
    }

    @Test
    void anInvalidAnswerIsRetriedOnce() {
        TestUser ada = newUser();
        when(llm.generateJson(any())).thenReturn(
                answer("Write", 2000, "URGENT", today.plusDays(30)), validAnswer());

        post(ada, "/api/v1/ai/breakdown", breakdownBody(null)).expectStatus().isOk();

        ArgumentCaptor<LlmRequest> sent = ArgumentCaptor.forClass(LlmRequest.class);
        verify(llm, times(2)).generateJson(sent.capture());
        assertThat(sent.getAllValues().get(1).prompt()).contains("couldn't be used")
                .contains("est_minutes must be between 5 and 480");
    }

    @Test
    void twoInvalidAnswersAreA502AndDoNotUseUpTheQuota() {
        TestUser ada = newUser();
        when(llm.generateJson(any())).thenReturn("not json", "{\"tasks\":[]}");

        post(ada, "/api/v1/ai/breakdown", breakdownBody(null)).expectStatus().isEqualTo(502)
                .expectBody().jsonPath("$.detail").isEqualTo("The AI gave an answer we couldn't use. Try again, or rephrase it.");
        get(ada, "/api/v1/ai/status").expectStatus().isOk().expectBody()
                .jsonPath("$.requestsLeftToday").isEqualTo(3);
    }

    @Test
    void aRefusalIsA400() {
        TestUser ada = newUser();
        when(llm.generateJson(any())).thenThrow(new LlmException(LlmException.Kind.REFUSED, "declined"));
        post(ada, "/api/v1/ai/breakdown", breakdownBody(null)).expectStatus().isBadRequest();
    }

    @Test
    void eachUserHasADailyQuota() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        when(llm.generateJson(any())).thenAnswer(inv -> validAnswer());
        for (int i = 0; i < 3; i++) {
            post(ada, "/api/v1/ai/breakdown", breakdownBody(null)).expectStatus().isOk();
        }
        post(ada, "/api/v1/ai/breakdown", breakdownBody(null)).expectStatus().isEqualTo(429)
                .expectHeader().exists("Retry-After");
        post(bob, "/api/v1/ai/breakdown", breakdownBody(null)).expectStatus().isOk();
        verify(llm, times(4)).generateJson(any());
    }

    @Test
    void requestsAreCheckedBeforeCallingTheAi() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        GoalResponse bobsGoal = post(bob, "/api/v1/goals", Map.of("title", "Bob's", "color", "sage"))
                .expectStatus().isCreated().expectBody(GoalResponse.class).returnResult().getResponseBody();

        post(ada, "/api/v1/ai/breakdown", Map.of("goal", "Essay", "deadline", today.minusDays(2).toString()))
                .expectStatus().isBadRequest();
        post(ada, "/api/v1/ai/breakdown", Map.of("goal", "Essay", "deadline", today.plusYears(2).toString()))
                .expectStatus().isBadRequest();
        post(ada, "/api/v1/ai/breakdown", Map.of("goal", " ", "deadline", today.toString()))
                .expectStatus().isBadRequest();
        post(ada, "/api/v1/ai/breakdown", breakdownBody(bobsGoal.id())).expectStatus().isNotFound();
        post(ada, "/api/v1/ai/breakdown/confirm", Map.of("goalId", bobsGoal.id(), "tasks", List.of(Map.of(
                "title", "x", "priority", "LOW", "plannedDate", today.toString())))).expectStatus().isNotFound();
        post(ada, "/api/v1/ai/breakdown/confirm", Map.of("tasks", List.of())).expectStatus().isBadRequest();
        verify(llm, never()).generateJson(any());
    }

    @Test
    void withoutAProviderAiFeaturesAreA503() {
        TestUser ada = newUser();
        when(llm.isAvailable()).thenReturn(false);
        post(ada, "/api/v1/ai/breakdown", breakdownBody(null)).expectStatus().isEqualTo(503);
        get(ada, "/api/v1/ai/status").expectStatus().isOk().expectBody().jsonPath("$.available").isEqualTo(false);
    }

    @Test
    void aiEndpointsNeedLogin() {
        rest.post().uri("/api/v1/ai/breakdown").exchange().expectStatus().isUnauthorized();
        rest.get().uri("/api/v1/ai/weekly-reviews").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void proposalsAreCorrectedByHowLongTasksReallyTook() {
        TestUser ada = newUser();
        // Five tasks estimated at 30 minutes that each took 60: median ratio 2, pulled toward 1 -> 1.5.
        for (int i = 0; i < 5; i++) {
            UUID taskId = UUID.randomUUID();
            Timestamp at = Timestamp.from(Instant.now().minusSeconds(3600L * (i + 1)));
            jdbc.sql("""
                    INSERT INTO tasks (id, user_id, title, planned_date, estimated_minutes, status, position,
                                       rolled_over_count, completed_at, created_at, updated_at)
                    VALUES (:id, :user, 'Done', :day, 30, 'DONE', :pos, 0, :at, :at, :at)""")
                    .param("id", taskId).param("user", ada.id()).param("day", today).param("pos", i).param("at", at)
                    .update();
            jdbc.sql("""
                    INSERT INTO focus_sessions (id, user_id, task_id, status, started_at, ended_at, focused_seconds,
                                                last_activity_at, created_at)
                    VALUES (:id, :user, :task, 'COMPLETED', :at, :at, 3600, :at, :at)""")
                    .param("id", UUID.randomUUID()).param("user", ada.id()).param("task", taskId).param("at", at)
                    .update();
        }
        get(ada, "/api/v1/ai/status").expectStatus().isOk().expectBody()
                .jsonPath("$.estimateRatio").isEqualTo(1.5)
                .jsonPath("$.estimateSamples").isEqualTo(5);

        when(llm.generateJson(any())).thenReturn(validAnswer());
        BreakdownProposal proposal = post(ada, "/api/v1/ai/breakdown", breakdownBody(null))
                .expectStatus().isOk().expectBody(BreakdownProposal.class).returnResult().getResponseBody();
        assertThat(proposal.tasks()).extracting(AiDtos.ProposedTask::estimatedMinutes, AiDtos.ProposedTask::adjustedMinutes)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(45, 70), org.assertj.core.groups.Tuple.tuple(120, 180));
    }

    private static final String REVIEW = """
            {"headline":"A steady week","summary":"You focused 1 hour.","wins":["Started early"],
             "patterns":["Mornings work"],"suggestions":["Plan Monday tonight"]}""";

    @Test
    void aWeeklyReviewIsWrittenFromAggregatedNumbers() {
        TestUser ada = newUser();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        post(ada, "/api/v1/tasks", Map.of("title", "Secret project name", "plannedDate", monday.toString()))
                .expectStatus().isCreated();
        when(llm.generateJson(any())).thenReturn(REVIEW);

        ReviewView review = post(ada, "/api/v1/ai/weekly-reviews", Map.of("weekStart", monday.toString()))
                .expectStatus().isOk().expectBody(ReviewView.class).returnResult().getResponseBody();
        assertThat(review.status()).isEqualTo(Status.READY);
        assertThat(review.content().headline()).isEqualTo("A steady week");

        ArgumentCaptor<LlmRequest> sent = ArgumentCaptor.forClass(LlmRequest.class);
        verify(llm).generateJson(sent.capture());
        assertThat(sent.getValue().prompt()).contains("Tasks planned: 1, done: 0")
                .as("task titles are never sent").doesNotContain("Secret project name");

        get(ada, "/api/v1/ai/weekly-reviews/" + monday).expectStatus().isOk().expectBody()
                .jsonPath("$.content.suggestions[0]").isEqualTo("Plan Monday tonight");
        get(ada, "/api/v1/ai/weekly-reviews").expectStatus().isOk().expectBody().jsonPath("$.length()").isEqualTo(1);
    }

    @Test
    void aQuietWeekOrABadWeekStartIsRejected() {
        TestUser ada = newUser();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        post(ada, "/api/v1/ai/weekly-reviews", Map.of("weekStart", monday.toString())).expectStatus().isBadRequest();
        post(ada, "/api/v1/ai/weekly-reviews", Map.of("weekStart", monday.plusDays(1).toString()))
                .expectStatus().isBadRequest();
        post(ada, "/api/v1/ai/weekly-reviews", Map.of("weekStart", monday.plusWeeks(1).toString()))
                .expectStatus().isBadRequest();
        get(ada, "/api/v1/ai/weekly-reviews/" + monday).expectStatus().isNotFound();
        verify(llm, never()).generateJson(any());
    }

    @Test
    void theScheduledReviewIsWrittenOncePerWeek() {
        TestUser ada = newUser();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        post(ada, "/api/v1/tasks", Map.of("title", "Read", "plannedDate", monday.toString())).expectStatus().isCreated();
        when(llm.generateJson(any())).thenReturn(REVIEW);

        assertThat(reviews.generateScheduled(ada.id(), monday)).isTrue();
        assertThat(reviews.generateScheduled(ada.id(), monday)).as("already written").isFalse();
        verify(llm, times(1)).generateJson(any());
        get(ada, "/api/v1/ai/status").expectStatus().isOk().expectBody()
                .jsonPath("$.requestsLeftToday").isEqualTo(3); // scheduled reviews are free
    }

    @Test
    void aFailedScheduledReviewIsMarkedAndCanBeRetriedByHand() {
        TestUser ada = newUser();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        post(ada, "/api/v1/tasks", Map.of("title", "Read", "plannedDate", monday.toString())).expectStatus().isCreated();
        when(llm.generateJson(any())).thenThrow(new LlmException(LlmException.Kind.FAILED, "down"));

        assertThat(reviews.generateScheduled(ada.id(), monday)).isFalse();
        get(ada, "/api/v1/ai/weekly-reviews/" + monday).expectStatus().isOk().expectBody()
                .jsonPath("$.status").isEqualTo("FAILED");

        reset(llm);
        when(llm.isAvailable()).thenReturn(true);
        when(llm.generateJson(any())).thenReturn(REVIEW);
        post(ada, "/api/v1/ai/weekly-reviews", Map.of("weekStart", monday.toString())).expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("READY");
    }
}
