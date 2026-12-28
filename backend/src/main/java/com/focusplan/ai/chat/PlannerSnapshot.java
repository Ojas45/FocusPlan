package com.focusplan.ai.chat;

import com.focusplan.planner.DateRange;
import com.focusplan.planner.GoalService;
import com.focusplan.planner.PlannerDtos.GoalResponse;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.PlannerDtos.TimeBlockResponse;
import com.focusplan.planner.TaskService;
import com.focusplan.planner.TaskStatus;
import com.focusplan.planner.TimeBlockService;
import com.focusplan.scheduling.SchedulingDtos.SettingsView;
import com.focusplan.scheduling.SchedulingService;
import com.focusplan.stats.StatsDtos.StreakStats;
import com.focusplan.stats.StatsDtos.TodayStats;
import com.focusplan.stats.StatsDtos.WeekStats;
import com.focusplan.stats.StatsService;
import com.focusplan.user.UserService;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * What the assistant may see of a user's planner, as text, with short refs (T1, G1) in place of ids. Task notes and
 * the user's email are never included.
 */
@Component
public class PlannerSnapshot {

    static final int PAST_DAYS = 14;
    static final int FUTURE_DAYS = 28;
    static final int MAX_TASKS = 150;
    static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    /** A snapshot, plus the ref lookups needed to turn the model's answer back into ids. */
    public record Snapshot(String text, LocalDate today, ZoneId zone, Map<String, TaskResponse> tasks,
            Map<String, GoalResponse> goals) {

        String goalTitle(UUID goalId) {
            return goals.values().stream().filter(g -> g.id().equals(goalId)).map(GoalResponse::title).findFirst()
                    .orElse("a goal");
        }
    }

    private final TaskService taskService;
    private final GoalService goalService;
    private final TimeBlockService blockService;
    private final SchedulingService scheduling;
    private final StatsService stats;
    private final UserService users;
    private final Clock clock;

    public PlannerSnapshot(TaskService taskService, GoalService goalService, TimeBlockService blockService,
            SchedulingService scheduling, StatsService stats, UserService users, Clock clock) {
        this.taskService = taskService;
        this.goalService = goalService;
        this.blockService = blockService;
        this.scheduling = scheduling;
        this.stats = stats;
        this.users = users;
        this.clock = clock;
    }

    public Snapshot take(UUID userId) {
        ZoneId zone = users.zoneOf(userId);
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), zone);
        LocalDate today = now.toLocalDate();
        StringBuilder out = new StringBuilder();
        out.append("Now: ").append(now.toLocalDate().getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL,
                Locale.ENGLISH)).append(' ').append(today).append(' ').append(now.format(TIME))
                .append(" (").append(zone.getId()).append(")\n");

        SettingsView settings = scheduling.settings(userId);
        out.append("Working hours ").append(settings.workStart().format(TIME)).append('-')
                .append(settings.workEnd().format(TIME)).append(", focus limit ")
                .append(duration(settings.dailyFocusLimitMinutes())).append(" a day.\n");

        java.time.LocalTime nowTime = now.toLocalTime();
        int hoursLeft = nowTime.isBefore(settings.workEnd())
                ? (int) java.time.Duration.between(nowTime.isAfter(settings.workStart()) ? nowTime : settings.workStart(),
                        settings.workEnd()).toMinutes()
                : 0;

        Map<String, GoalResponse> goals = new LinkedHashMap<>();
        Map<UUID, String> goalRefs = new HashMap<>();
        for (GoalResponse g : goalService.list(userId, false)) {
            String ref = "G" + (goals.size() + 1);
            goals.put(ref, g);
            goalRefs.put(g.id(), ref);
        }
        out.append("\nGoals:\n");
        if (goals.isEmpty()) out.append("(none)\n");
        goals.forEach((ref, g) -> out.append(ref).append(" | ").append(oneLine(g.title())).append('\n'));

        List<TaskResponse> all = taskService.list(userId, DateRange.of(today.minusDays(PAST_DAYS), today.plusDays(FUTURE_DAYS)))
                .stream()
                .filter(t -> t.status() == TaskStatus.TODO || !t.plannedDate().isBefore(today.minusDays(7)))
                .sorted(Comparator.comparing((TaskResponse t) -> t.status() != TaskStatus.TODO)
                        .thenComparing(TaskResponse::plannedDate).thenComparingInt(TaskResponse::position))
                .limit(MAX_TASKS)
                .sorted(Comparator.comparing(TaskResponse::plannedDate).thenComparingInt(TaskResponse::position))
                .toList();
        Map<String, TaskResponse> tasks = new LinkedHashMap<>();
        out.append("\nTasks from ").append(today.minusDays(PAST_DAYS)).append(" to ").append(today.plusDays(FUTURE_DAYS))
                .append(" (ref | day | status | estimate | priority | deadline | goal | title). TODO before today = overdue.\n");
        if (all.isEmpty()) out.append("(none)\n");
        for (TaskResponse t : all) {
            String ref = "T" + (tasks.size() + 1);
            tasks.put(ref, t);
            out.append(ref).append(" | ").append(t.plannedDate()).append(' ').append(shortDay(t.plannedDate()))
                    .append(" | ").append(t.status())
                    .append(" | ").append(t.estimatedMinutes() == null ? "no estimate" : duration(t.estimatedMinutes()))
                    .append(" | ").append(t.priority())
                    .append(" | ").append(t.deadline() == null ? "no deadline" : "due " + t.deadline())
                    .append(" | ").append(t.goalId() == null ? "-" : goalRefs.getOrDefault(t.goalId(), "-"))
                    .append(" | ").append(oneLine(t.title())).append('\n');
        }

        List<TaskResponse> todayLeft = all.stream()
                .filter(t -> t.status() == TaskStatus.TODO && t.plannedDate().equals(today)).toList();
        long overdue = all.stream().filter(t -> t.status() == TaskStatus.TODO && t.plannedDate().isBefore(today)).count();
        int todayMinutes = todayLeft.stream().mapToInt(t -> t.estimatedMinutes() == null ? 0 : t.estimatedMinutes()).sum();
        out.append("\nToday at a glance: ").append(todayLeft.size()).append(" tasks still to do, ")
                .append(duration(todayMinutes)).append(" estimated")
                .append(todayLeft.stream().anyMatch(t -> t.estimatedMinutes() == null) ? " (some have no estimate)" : "")
                .append("; ").append(duration(hoursLeft)).append(" of working hours left; focus limit ")
                .append(duration(settings.dailyFocusLimitMinutes())).append("; ").append(overdue)
                .append(" overdue tasks.\n");

        out.append("\nCalendar, next 7 days (local times; PLAN = time set for a task, BUSY = unavailable, "
                + "PREFERRED = preferred focus time):\n");
        List<TimeBlockResponse> blocks = blockService.list(userId, DateRange.of(today, today.plusDays(6)));
        if (blocks.isEmpty()) out.append("(nothing)\n");
        for (TimeBlockResponse b : blocks) {
            LocalDateTime s = LocalDateTime.ofInstant(b.startAt(), zone);
            LocalDateTime e = LocalDateTime.ofInstant(b.endAt(), zone);
            out.append(s.toLocalDate()).append(' ').append(shortDay(s.toLocalDate())).append(' ')
                    .append(s.format(TIME)).append('-').append(e.format(TIME)).append(' ').append(b.kind())
                    .append(b.auto() ? " (by the scheduler)" : "").append(' ')
                    // Meetings from the user's own calendar: their times matter, their titles are nobody's business.
                    .append(b.calendarId() != null ? "(from their calendar)" : oneLine(b.title())).append('\n');
        }

        TodayStats day = stats.today(userId);
        WeekStats week = stats.week(userId, today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)));
        StreakStats streak = stats.streak(userId);
        out.append("\nFocus: today ").append(duration(day.focusMinutes())).append(" in ").append(day.sessionsCompleted())
                .append(" sessions; ").append(day.tasksDone()).append(" of ").append(day.tasksTotal())
                .append(" of today's tasks done. This week ").append(duration(week.totalMinutes())).append(" (");
        out.append(String.join(", ", week.days().stream()
                .map(d -> shortDay(d.date()).substring(0, 3) + " " + duration(d.focusMinutes())).toList()));
        out.append("). By goal this week: ");
        out.append(week.goals().isEmpty() ? "none" : String.join(", ", week.goals().stream()
                .map(g -> (g.title() == null ? "no goal" : oneLine(g.title())) + " " + duration(g.focusMinutes()))
                .toList()));
        out.append(". Streak ").append(streak.current()).append(" days (longest ").append(streak.longest())
                .append("; a day counts with ").append(streak.thresholdMinutes()).append("m of focus).\n");

        return new Snapshot(out.toString(), today, zone, tasks, goals);
    }

    static String shortDay(LocalDate date) {
        return date.format(DAY);
    }

    static String duration(int minutes) {
        if (minutes < 60) return minutes + "m";
        return minutes % 60 == 0 ? minutes / 60 + "h" : minutes / 60 + "h " + minutes % 60 + "m";
    }

    private static String oneLine(String s) {
        return s.replaceAll("\\s+", " ").strip();
    }
}
