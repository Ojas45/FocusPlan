package com.focusplan.ai.chat;

import com.focusplan.ai.chat.ChatDtos.ActionStatus;
import com.focusplan.ai.chat.ChatDtos.ActionType;
import com.focusplan.ai.chat.ChatDtos.ChatAction;
import com.focusplan.ai.chat.ChatDtos.ModelAction;
import com.focusplan.ai.chat.ChatDtos.ModelAnswer;
import com.focusplan.ai.chat.PlannerSnapshot.Snapshot;
import com.focusplan.planner.BlockKind;
import com.focusplan.planner.PlannerDtos.GoalResponse;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.TaskPriority;
import com.focusplan.planner.TaskStatus;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Checks the model's answer against the snapshot it was given, and turns valid actions into stored ones. */
final class ChatRules {

    static final int MAX_ACTIONS = 8;
    static final int MAX_REPLY = 4000;
    static final int MAX_DAYS_AHEAD = 365;
    static final int MAX_BLOCK_DAYS_AHEAD = 60;

    private ChatRules() {}

    /** Everything wrong with the answer, phrased so it can be fed back to the model. Empty = usable. */
    static List<String> problems(ModelAnswer answer, Snapshot snap) {
        List<String> problems = new ArrayList<>();
        if (answer.reply() == null || answer.reply().isBlank()) {
            problems.add("reply is empty; always write a reply.");
        } else if (answer.reply().length() > MAX_REPLY) {
            problems.add("reply is longer than " + MAX_REPLY + " characters; keep it short.");
        }
        List<ModelAction> actions = answer.actions() == null ? List.of() : answer.actions();
        if (actions.size() > MAX_ACTIONS) {
            problems.add("There are " + actions.size() + " actions; suggest at most " + MAX_ACTIONS + ".");
        }
        for (int i = 0; i < actions.size(); i++) {
            ModelAction a = actions.get(i);
            String label = "Action " + (i + 1);
            if (a == null) {
                problems.add(label + " is empty.");
                continue;
            }
            ActionType type = enumOf(ActionType.class, a.type());
            if (type == null) {
                problems.add(label + " has type " + a.type() + "; use CREATE_TASK, UPDATE_TASK, COMPLETE_TASK, "
                        + "ADD_BLOCK or PLAN_WEEK.");
                continue;
            }
            label += " (" + type + ")";
            switch (type) {
                case CREATE_TASK -> {
                    requireTitle(problems, label, a.title(), 300);
                    requireDate(problems, label, "date", a.date(), snap.today(), MAX_DAYS_AHEAD, true);
                    checkTaskFields(problems, label, a, snap);
                }
                case UPDATE_TASK -> {
                    requireTask(problems, label, a.task(), snap, false);
                    if (a.title() != null) requireTitle(problems, label, a.title(), 300);
                    if (a.date() != null) requireDate(problems, label, "date", a.date(), snap.today(), MAX_DAYS_AHEAD, true);
                    checkTaskFields(problems, label, a, snap);
                    if (a.title() == null && a.date() == null && a.minutes() == null && a.priority() == null
                            && a.deadline() == null && a.goal() == null) {
                        problems.add(label + " changes nothing; set at least one field to change.");
                    }
                }
                case COMPLETE_TASK -> requireTask(problems, label, a.task(), snap, true);
                case ADD_BLOCK -> {
                    requireTitle(problems, label, a.title(), 200);
                    requireDate(problems, label, "date", a.date(), snap.today(), MAX_BLOCK_DAYS_AHEAD, true);
                    LocalTime start = time(problems, label, "start", a.start());
                    LocalTime end = time(problems, label, "end", a.end());
                    if (start != null && end != null && !end.isAfter(start)) {
                        problems.add(label + "'s end must be after its start, on the same day.");
                    }
                    BlockKind kind = enumOf(BlockKind.class, a.kind());
                    if (kind != BlockKind.BUSY && kind != BlockKind.PREFERRED) {
                        problems.add(label + "'s kind must be BUSY or PREFERRED.");
                    }
                }
                case PLAN_WEEK -> { }
            }
        }
        return problems;
    }

    private static void checkTaskFields(List<String> problems, String label, ModelAction a, Snapshot snap) {
        if (a.minutes() != null && (a.minutes() < 1 || a.minutes() > 1440)) {
            problems.add(label + "'s minutes must be from 1 to 1440, or null.");
        }
        if (a.priority() != null && enumOf(TaskPriority.class, a.priority()) == null) {
            problems.add(label + "'s priority must be HIGH, MEDIUM, LOW or null.");
        }
        if (a.deadline() != null) {
            requireDate(problems, label, "deadline", a.deadline(), snap.today(), MAX_DAYS_AHEAD, true);
        }
        if (a.goal() != null && !snap.goals().containsKey(a.goal().strip())) {
            problems.add(label + "'s goal " + a.goal() + " isn't one of the G refs in <planner>.");
        }
    }

    private static void requireTask(List<String> problems, String label, String ref, Snapshot snap, boolean mustBeTodo) {
        TaskResponse task = ref == null ? null : snap.tasks().get(ref.strip());
        if (task == null) {
            problems.add(label + " needs task set to one of the T refs in <planner>" + (ref == null ? "." : "; " + ref
                    + " isn't one."));
        } else if (mustBeTodo && task.status() != TaskStatus.TODO) {
            problems.add(label + ": " + ref + " is already " + task.status() + ".");
        }
    }

    private static void requireTitle(List<String> problems, String label, String title, int max) {
        if (title == null || title.isBlank()) {
            problems.add(label + " needs a title.");
        } else if (title.strip().length() > max) {
            problems.add(label + "'s title is longer than " + max + " characters.");
        }
    }

    private static void requireDate(List<String> problems, String label, String field, String value, LocalDate today,
            int maxDaysAhead, boolean required) {
        if (value == null) {
            if (required) problems.add(label + " needs " + field + " (YYYY-MM-DD).");
            return;
        }
        try {
            LocalDate date = LocalDate.parse(value.strip());
            if (date.isBefore(today) || date.isAfter(today.plusDays(maxDaysAhead))) {
                problems.add(label + "'s " + field + " " + date + " must be from " + today + " to "
                        + today.plusDays(maxDaysAhead) + ".");
            }
        } catch (DateTimeParseException e) {
            problems.add(label + "'s " + field + " must be a date like " + today + ".");
        }
    }

    private static LocalTime time(List<String> problems, String label, String field, String value) {
        try {
            return LocalTime.parse(value == null ? "" : value.strip());
        } catch (DateTimeParseException e) {
            problems.add(label + " needs " + field + " as HH:mm, like 09:30.");
            return null;
        }
    }

    static <E extends Enum<E>> E enumOf(Class<E> type, String value) {
        if (value == null) return null;
        try {
            return Enum.valueOf(type, value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Turns a validated answer's actions into stored, proposed actions with ids and a summary. */
    static List<ChatAction> toActions(ModelAnswer answer, Snapshot snap) {
        if (answer.actions() == null) return List.of();
        return answer.actions().stream().map(a -> toAction(a, snap)).toList();
    }

    private static ChatAction toAction(ModelAction a, Snapshot snap) {
        ActionType type = enumOf(ActionType.class, a.type());
        TaskResponse task = a.task() == null ? null : snap.tasks().get(a.task().strip());
        GoalResponse goal = a.goal() == null ? null : snap.goals().get(a.goal().strip());
        String title = a.title() == null ? null : a.title().strip();
        LocalDate date = a.date() == null ? null : LocalDate.parse(a.date().strip());
        LocalDate deadline = a.deadline() == null ? null : LocalDate.parse(a.deadline().strip());
        TaskPriority priority = enumOf(TaskPriority.class, a.priority());
        LocalTime start = type == ActionType.ADD_BLOCK ? LocalTime.parse(a.start().strip()) : null;
        LocalTime end = type == ActionType.ADD_BLOCK ? LocalTime.parse(a.end().strip()) : null;
        BlockKind kind = type == ActionType.ADD_BLOCK ? enumOf(BlockKind.class, a.kind()) : null;
        Integer minutes = type == ActionType.CREATE_TASK || type == ActionType.UPDATE_TASK ? a.minutes() : null;
        if (type != ActionType.CREATE_TASK && type != ActionType.UPDATE_TASK) {
            priority = null;
            deadline = null;
            goal = null;
        }
        if (type == ActionType.COMPLETE_TASK || type == ActionType.PLAN_WEEK) {
            title = null;
            date = null;
        }
        String summary = summary(type, task, goal, title, date, start, end, minutes, priority, deadline, kind);
        return new ChatAction(type, summary, task == null || type == ActionType.CREATE_TASK ? null : task.id(), title,
                date, start, end, minutes, priority, deadline, goal == null ? null : goal.id(), kind,
                ActionStatus.PROPOSED, null);
    }

    private static String summary(ActionType type, TaskResponse task, GoalResponse goal, String title, LocalDate date,
            LocalTime start, LocalTime end, Integer minutes, TaskPriority priority, LocalDate deadline, BlockKind kind) {
        return switch (type) {
            case CREATE_TASK -> {
                List<String> details = taskDetails(minutes, priority, deadline, goal);
                yield "Add \u201c" + title + "\u201d on " + PlannerSnapshot.shortDay(date)
                        + (details.isEmpty() ? "" : " (" + String.join(", ", details) + ")");
            }
            case UPDATE_TASK -> {
                List<String> changes = new ArrayList<>();
                if (title != null) changes.add("rename to \u201c" + title + "\u201d");
                if (date != null) changes.add("move to " + PlannerSnapshot.shortDay(date));
                if (minutes != null) changes.add("estimate " + PlannerSnapshot.duration(minutes));
                if (priority != null) changes.add(priority.name().charAt(0) + priority.name().substring(1).toLowerCase(Locale.ROOT) + " priority");
                if (deadline != null) changes.add("due " + PlannerSnapshot.shortDay(deadline));
                if (goal != null) changes.add("goal " + goal.title());
                String change = String.join(", ", changes);
                yield "\u201c" + task.title() + "\u201d: " + change;
            }
            case COMPLETE_TASK -> "Mark \u201c" + task.title() + "\u201d done";
            case ADD_BLOCK -> "Add " + (kind == BlockKind.BUSY ? "busy time" : "focus time") + " \u201c" + title
                    + "\u201d on " + PlannerSnapshot.shortDay(date) + ", " + start + "\u2013" + end;
            case PLAN_WEEK -> "Plan the next 7 days with the scheduler";
        };
    }

    private static List<String> taskDetails(Integer minutes, TaskPriority priority, LocalDate deadline,
            GoalResponse goal) {
        List<String> details = new ArrayList<>();
        if (minutes != null) details.add(PlannerSnapshot.duration(minutes));
        if (priority != null) details.add(priority.name().charAt(0) + priority.name().substring(1).toLowerCase(Locale.ROOT) + " priority");
        if (deadline != null) details.add("due " + PlannerSnapshot.shortDay(deadline));
        if (goal != null) details.add(goal.title());
        return details;
    }
}
