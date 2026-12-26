package com.focusplan.telegram;

import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.TaskStatus;
import com.focusplan.stats.StatsDtos.StreakStats;
import com.focusplan.stats.StatsDtos.TodayStats;
import java.util.List;

/** The bot's longer messages. Plain text; no database, no clock. */
final class Messages {

    static final int MAX_LISTED = 20;
    private static final int MAX_TITLE = 80;

    private Messages() {}

    static String help() {
        return """
                What I can do:
                /today - your tasks and focus time today
                /start <task> <minutes> - start focusing, by number from /today or by name
                /stop - finish the session
                /unlink - disconnect this chat

                Example: /start Read chapter 4 25""";
    }

    static String notLinked(String siteUrl) {
        return "This chat isn't linked to a FocusPlan account yet. In FocusPlan, open Settings, then Telegram, and press "
                + "\"Connect Telegram\"." + (siteUrl.isEmpty() ? "" : "\n" + siteUrl + "/settings");
    }

    static String today(List<TaskResponse> tasks, TodayStats stats, String running) {
        StringBuilder text = new StringBuilder();
        if (running != null) {
            text.append("Now: ").append(running).append("\n\n");
        }
        List<TaskResponse> open = tasks.stream().filter(t -> t.status() == TaskStatus.TODO).toList();
        List<TaskResponse> done = tasks.stream().filter(t -> t.status() == TaskStatus.DONE).toList();
        if (open.isEmpty() && done.isEmpty()) {
            text.append("Nothing planned today. Start something with /start <task> <minutes>.");
        } else {
            text.append(open.isEmpty() ? "Everything planned for today is done." : "To do today:");
            for (int i = 0; i < Math.min(open.size(), MAX_LISTED); i++) {
                TaskResponse t = open.get(i);
                text.append('\n').append(i + 1).append(". ").append(shorten(t.title()));
                if (t.estimatedMinutes() != null) {
                    text.append(" (").append(duration(t.estimatedMinutes())).append(')');
                }
            }
            more(text, open.size());
            if (!done.isEmpty()) {
                text.append("\n\nDone:");
                done.stream().limit(MAX_LISTED).forEach(t -> text.append("\n✓ ").append(shorten(t.title())));
                more(text, done.size());
            }
        }
        return text.append("\n\nFocused today: ").append(duration(stats.focusMinutes())).toString();
    }

    /** The nightly check-in. */
    static String checkIn(List<TaskResponse> tasks, TodayStats stats, StreakStats streak, String siteUrl) {
        List<TaskResponse> open = tasks.stream().filter(t -> t.status() == TaskStatus.TODO).toList();
        StringBuilder text = new StringBuilder("Evening check-in\n\nFocused today: ").append(duration(stats.focusMinutes()));
        if (stats.tasksTotal() > 0) {
            text.append("\nTasks done: ").append(stats.tasksDone()).append(" of ").append(stats.tasksTotal());
        }
        if (streak.todayCounts()) {
            text.append("\nStreak: ").append(days(streak.current())).append(", and today counts");
        } else if (streak.current() > 0) {
            int left = Math.max(1, streak.thresholdMinutes() - stats.focusMinutes());
            text.append("\nStreak: ").append(days(streak.current())).append(". ").append(duration(left))
                    .append(" more focus today keeps it going");
        }
        if (!open.isEmpty()) {
            text.append("\n\nStill open (these move to tomorrow):");
            open.stream().limit(5).forEach(t -> text.append("\n- ").append(shorten(t.title())));
            if (open.size() > 5) {
                text.append("\n…and ").append(open.size() - 5).append(" more");
            }
        }
        text.append("\n\nTake a minute to plan tomorrow.");
        if (!siteUrl.isEmpty()) {
            text.append('\n').append(siteUrl).append("/planner");
        }
        return text.toString();
    }

    private static void more(StringBuilder text, int size) {
        if (size > MAX_LISTED) {
            text.append("\n…and ").append(size - MAX_LISTED).append(" more");
        }
    }

    static String shorten(String title) {
        return title.length() <= MAX_TITLE ? title : title.substring(0, MAX_TITLE - 1).strip() + "…";
    }

    static String duration(int minutes) {
        if (minutes < 60) return minutes + "m";
        return minutes / 60 + "h" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + "m");
    }

    private static String days(int n) {
        return n + (n == 1 ? " day" : " days");
    }

    /** "ada@example.com" as "a***@example.com": enough to recognise your own account. */
    static String maskEmail(String email) {
        int at = email.indexOf('@');
        return at < 1 ? "***" : email.charAt(0) + "***" + email.substring(at);
    }
}
