package com.focusplan.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.ai.chat.ChatDtos.ActionStatus;
import com.focusplan.ai.chat.ChatDtos.ChatAction;
import com.focusplan.ai.chat.ChatDtos.ModelAction;
import com.focusplan.ai.chat.ChatDtos.ModelAnswer;
import com.focusplan.ai.chat.PlannerSnapshot.Snapshot;
import com.focusplan.planner.PlannerDtos.GoalResponse;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.TaskPriority;
import com.focusplan.planner.TaskStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The gate between what the model says and what the user is offered. */
class ChatRulesTest {

    private static final LocalDate TODAY = LocalDate.parse("2030-03-04");
    private static final TaskResponse OPEN = task("Write essay", TaskStatus.TODO);
    private static final TaskResponse DONE = task("Read", TaskStatus.DONE);
    private static final GoalResponse GOAL = new GoalResponse(UUID.randomUUID(), "Pass history", "teal", false, Instant.EPOCH);
    private static final Snapshot SNAP = new Snapshot("", TODAY, ZoneOffset.UTC, Map.of("T1", OPEN, "T2", DONE), Map.of("G1", GOAL));

    private static TaskResponse task(String title, TaskStatus status) {
        return new TaskResponse(UUID.randomUUID(), title, null, TODAY, null, null, status, TaskPriority.MEDIUM, null, 0, 0,
                null, Instant.EPOCH);
    }

    private static ModelAction create(String title, String date, Integer minutes, String priority, String deadline, String goal) {
        return new ModelAction("CREATE_TASK", null, title, date, null, null, minutes, priority, deadline, goal, null);
    }

    private static ModelAction update(String ref, String title, Integer minutes) {
        return new ModelAction("UPDATE_TASK", ref, title, null, null, null, minutes, null, null, null, null);
    }

    private static ModelAction block(String date, String start, String end, String kind) {
        return new ModelAction("ADD_BLOCK", null, "Dentist", date, start, end, null, null, null, null, kind);
    }

    private static ModelAction complete(String ref) {
        return new ModelAction("COMPLETE_TASK", ref, null, null, null, null, null, null, null, null, null);
    }

    private static List<String> problems(ModelAction... actions) {
        return ChatRules.problems(new ModelAnswer("Sure.", Arrays.asList(actions)), SNAP);
    }

    @Test
    void acceptsGoodActionsAndDescribesThem() {
        ModelAction[] good = {create(" Outline ", "2030-03-05", 90, "high", "2030-03-08", "G1"), update("T1", "Write the essay", 60),
                complete("T1"), block("2030-03-06", "15:00", "16:00", "BUSY"),
                new ModelAction("plan_week", null, null, null, null, null, null, null, null, null, null)};
        assertThat(problems(good)).isEmpty();
        List<ChatAction> actions = ChatRules.toActions(new ModelAnswer("Sure.", List.of(good)), SNAP);
        assertThat(actions).extracting(ChatAction::summary).containsExactly(
                "Add “Outline” on Tue 5 Mar (1h 30m, High priority, due Fri 8 Mar, Pass history)",
                "“Write essay”: rename to “Write the essay”, estimate 1h",
                "Mark “Write essay” done",
                "Add busy time “Dentist” on Wed 6 Mar, 15:00–16:00",
                "Plan the next 7 days with the scheduler");
        assertThat(actions).allMatch(a -> a.status() == ActionStatus.PROPOSED);
        assertThat(actions.get(0).goalId()).isEqualTo(GOAL.id());
        assertThat(actions.get(1).taskId()).isEqualTo(OPEN.id());
    }

    @Test
    void refusesThingsThatAreNotInThePlanner() {
        assertThat(problems(complete("T9"))).singleElement().asString().contains("T9 isn't one");
        assertThat(problems(complete(null))).hasSize(1);
        assertThat(problems(complete("T2"))).singleElement().asString().contains("already DONE");
        assertThat(problems(create("A", "2030-03-05", null, null, null, "G7"))).singleElement().asString().contains("G7");
    }

    @Test
    void refusesValuesOutOfRange() {
        assertThat(problems(create("A", "2030-03-03", null, null, null, null))).as("yesterday").hasSize(1);
        assertThat(problems(create("A", "2031-03-06", null, null, null, null))).as("over a year away").hasSize(1);
        assertThat(problems(create("A", "tomorrow", null, null, null, null))).hasSize(1);
        assertThat(problems(create("A", null, null, null, null, null))).hasSize(1);
        assertThat(problems(create(" ", "2030-03-05", 0, "URGENT", "soon", null))).hasSize(4);
        assertThat(problems(create("x".repeat(301), "2030-03-05", 1441, null, null, null))).hasSize(2);
        assertThat(problems(update("T1", null, null))).singleElement().asString().contains("changes nothing");
    }

    @Test
    void refusesBlocksThatCannotBePlaced() {
        assertThat(problems(block("2030-03-06", "16:00", "15:00", "BUSY"))).hasSize(1);
        assertThat(problems(block("2030-03-06", "9am", null, "PREFERRED"))).hasSize(2);
        assertThat(problems(block("2030-06-06", "09:00", "10:00", "FOCUS"))).as("too far ahead, wrong kind").hasSize(2);
    }

    @Test
    void checksTheAnswerAsAWhole() {
        assertThat(ChatRules.problems(new ModelAnswer(" ", null), SNAP)).hasSize(1);
        assertThat(ChatRules.problems(new ModelAnswer("x".repeat(4001), List.of()), SNAP)).hasSize(1);
        assertThat(problems(Collections.nCopies(9, complete("T1")).toArray(ModelAction[]::new))).hasSize(1);
        assertThat(problems(null, new ModelAction("DELETE_ALL", null, null, null, null, null, null, null, null, null, null)))
                .hasSize(2);
        assertThat(ChatRules.toActions(new ModelAnswer("Hi", null), SNAP)).isEmpty();
    }
}
