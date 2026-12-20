package com.focusplan.planner;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.planner.PlannerDtos.GoalResponse;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.PlannerDtos.TimeBlockResponse;
import com.focusplan.support.IntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;

class PlannerIntegrationTests extends IntegrationTest {

    private static final ParameterizedTypeReference<List<TaskResponse>> TASKS = new ParameterizedTypeReference<>() {};

    private GoalResponse createGoal(TestUser user, String title) {
        return post(user, "/api/v1/goals", Map.of("title", title, "color", "petrol"))
                .expectStatus().isCreated().expectBody(GoalResponse.class).returnResult().getResponseBody();
    }

    private TaskResponse createTask(TestUser user, String title, String date, Object goalId) {
        Map<String, Object> body = new HashMap<>(Map.of("title", title, "plannedDate", date, "estimatedMinutes", 30));
        if (goalId != null) body.put("goalId", goalId);
        return post(user, "/api/v1/tasks", body)
                .expectStatus().isCreated().expectBody(TaskResponse.class).returnResult().getResponseBody();
    }

    private List<TaskResponse> listTasks(TestUser user, String from, String to) {
        return get(user, "/api/v1/tasks?from=" + from + "&to=" + to)
                .expectStatus().isOk().expectBody(TASKS).returnResult().getResponseBody();
    }

    @Test
    void goalsAndTasksLifecycle() {
        TestUser ada = newUser();
        GoalResponse goal = createGoal(ada, "Ship v1");

        TaskResponse first = createTask(ada, "Write spec", "2027-03-01", goal.id());
        TaskResponse second = createTask(ada, "Review PRs", "2027-03-01", null);
        createTask(ada, "Next week", "2027-03-08", null);
        assertThat(first.goalId()).isEqualTo(goal.id());
        assertThat(first.status()).isEqualTo(TaskStatus.TODO);
        assertThat(second.position()).isEqualTo(first.position() + 1);

        assertThat(listTasks(ada, "2027-03-01", "2027-03-07")).extracting(TaskResponse::title)
                .containsExactly("Write spec", "Review PRs");

        TaskResponse moved = post(ada, "/api/v1/tasks/" + second.id() + "/move", Map.of("date", "2027-03-03"))
                .expectStatus().isOk().expectBody(TaskResponse.class).returnResult().getResponseBody();
        assertThat(moved.plannedDate()).hasToString("2027-03-03");
        assertThat(moved.rolledOverCount()).as("a manual move isn't a rollover").isZero();

        TaskResponse done = post(ada, "/api/v1/tasks/" + first.id() + "/complete", null)
                .expectStatus().isOk().expectBody(TaskResponse.class).returnResult().getResponseBody();
        assertThat(done.status()).isEqualTo(TaskStatus.DONE);
        assertThat(done.completedAt()).isNotNull();

        TaskResponse skipped = post(ada, "/api/v1/tasks/" + second.id() + "/skip", null)
                .expectStatus().isOk().expectBody(TaskResponse.class).returnResult().getResponseBody();
        assertThat(skipped.status()).isEqualTo(TaskStatus.SKIPPED);

        TaskResponse reopened = post(ada, "/api/v1/tasks/" + first.id() + "/reopen", null)
                .expectStatus().isOk().expectBody(TaskResponse.class).returnResult().getResponseBody();
        assertThat(reopened.status()).isEqualTo(TaskStatus.TODO);
        assertThat(reopened.completedAt()).isNull();

        TaskResponse edited = put(ada, "/api/v1/tasks/" + first.id(),
                Map.of("title", "Write the spec", "plannedDate", "2027-03-01", "estimatedMinutes", 90, "notes", "  "))
                .expectStatus().isOk().expectBody(TaskResponse.class).returnResult().getResponseBody();
        assertThat(edited.title()).isEqualTo("Write the spec");
        assertThat(edited.goalId()).as("omitting goalId unlinks the goal").isNull();
        assertThat(edited.notes()).isNull();

        // Deleting a goal keeps its tasks.
        put(ada, "/api/v1/tasks/" + first.id(),
                Map.of("title", "Write the spec", "plannedDate", "2027-03-01", "goalId", goal.id()))
                .expectStatus().isOk();
        delete(ada, "/api/v1/goals/" + goal.id()).expectStatus().isNoContent();
        assertThat(get(ada, "/api/v1/tasks/" + first.id()).expectStatus().isOk()
                .expectBody(TaskResponse.class).returnResult().getResponseBody().goalId()).isNull();

        delete(ada, "/api/v1/tasks/" + first.id()).expectStatus().isNoContent();
        get(ada, "/api/v1/tasks/" + first.id()).expectStatus().isNotFound();
    }

    @Test
    void usersCannotSeeOrTouchEachOthersData() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        GoalResponse adasGoal = createGoal(ada, "Private goal");
        TaskResponse adasTask = createTask(ada, "Private task", "2027-03-01", null);

        assertThat(listTasks(bob, "2027-03-01", "2027-03-01")).isEmpty();
        get(bob, "/api/v1/tasks/" + adasTask.id()).expectStatus().isNotFound();
        post(bob, "/api/v1/tasks/" + adasTask.id() + "/complete", null).expectStatus().isNotFound();
        post(bob, "/api/v1/tasks/" + adasTask.id() + "/move", Map.of("date", "2027-03-02")).expectStatus().isNotFound();
        put(bob, "/api/v1/tasks/" + adasTask.id(), Map.of("title", "Mine now", "plannedDate", "2027-03-01"))
                .expectStatus().isNotFound();
        delete(bob, "/api/v1/tasks/" + adasTask.id()).expectStatus().isNotFound();
        delete(bob, "/api/v1/goals/" + adasGoal.id()).expectStatus().isNotFound();

        // Can't link your own task or block to someone else's goal or task.
        post(bob, "/api/v1/tasks", Map.of("title", "Sneaky", "plannedDate", "2027-03-01", "goalId", adasGoal.id()))
                .expectStatus().isNotFound();
        post(bob, "/api/v1/time-blocks", Map.of("title", "Sneaky", "startAt", "2027-03-01T09:00:00Z",
                "endAt", "2027-03-01T10:00:00Z", "taskId", adasTask.id())).expectStatus().isNotFound();

        assertThat(get(ada, "/api/v1/tasks/" + adasTask.id()).expectStatus().isOk()
                .expectBody(TaskResponse.class).returnResult().getResponseBody().title()).isEqualTo("Private task");
    }

    @Test
    void timeBlocksAreListedByTheUsersLocalDays() {
        TestUser ada = newUser("Asia/Kolkata"); // UTC+05:30
        TaskResponse task = createTask(ada, "Deep work", "2027-03-01", null);

        // 2027-03-01 08:00–10:00 in Kolkata is 02:30–04:30 UTC on the same date.
        TimeBlockResponse block = post(ada, "/api/v1/time-blocks", Map.of("title", "Deep work",
                "startAt", "2027-03-01T02:30:00Z", "endAt", "2027-03-01T04:30:00Z", "taskId", task.id()))
                .expectStatus().isCreated().expectBody(TimeBlockResponse.class).returnResult().getResponseBody();
        // 2027-03-01 23:00 Kolkata is 17:30 UTC; still March 1st locally.
        post(ada, "/api/v1/time-blocks", Map.of("title", "Late", "startAt", "2027-03-01T17:30:00Z",
                "endAt", "2027-03-01T18:00:00Z")).expectStatus().isCreated();
        // 2027-03-02 05:00 Kolkata is 2027-03-01T23:30Z: a UTC March 1st that is locally March 2nd.
        post(ada, "/api/v1/time-blocks", Map.of("title", "Next day", "startAt", "2027-03-01T23:30:00Z",
                "endAt", "2027-03-02T00:30:00Z")).expectStatus().isCreated();

        List<TimeBlockResponse> march1 = get(ada, "/api/v1/time-blocks?from=2027-03-01&to=2027-03-01")
                .expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<TimeBlockResponse>>() {}).returnResult().getResponseBody();
        assertThat(march1).extracting(TimeBlockResponse::title).containsExactly("Deep work", "Late");
        assertThat(march1.getFirst().taskId()).isEqualTo(task.id());

        put(ada, "/api/v1/time-blocks/" + block.id(), Map.of("title", "Deep work",
                "startAt", "2027-03-01T04:30:00Z", "endAt", "2027-03-01T02:30:00Z")).expectStatus().isBadRequest();
        delete(ada, "/api/v1/time-blocks/" + block.id()).expectStatus().isNoContent();
    }

    @Test
    void rejectsBadInput() {
        TestUser ada = newUser();
        post(ada, "/api/v1/tasks", Map.of("title", "", "plannedDate", "2027-03-01")).expectStatus().isBadRequest();
        post(ada, "/api/v1/tasks", Map.of("title", "x", "plannedDate", "2027-03-01", "estimatedMinutes", 0))
                .expectStatus().isBadRequest();
        post(ada, "/api/v1/goals", Map.of("title", "x", "color", "#ff0000")).expectStatus().isBadRequest();
        get(ada, "/api/v1/tasks?from=2027-03-10&to=2027-03-01").expectStatus().isBadRequest();
        get(ada, "/api/v1/tasks?from=2027-01-01&to=2027-12-31").expectStatus().isBadRequest();
        get(ada, "/api/v1/tasks?from=yesterday&to=2027-03-01").expectStatus().isBadRequest();
    }

    @Test
    void plannerRequiresLogin() {
        rest.get().uri("/api/v1/tasks?from=2027-03-01&to=2027-03-01").exchange().expectStatus().isUnauthorized();
        rest.get().uri("/api/v1/goals").exchange().expectStatus().isUnauthorized();
    }
}
