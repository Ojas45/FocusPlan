package com.focusplan.progress;

import java.util.function.Predicate;

/** Badges and the rule that earns each. Rules read {@link Facts}, so they are checked the same way every time. */
public enum Badge {
    FIRST_FOCUS("First focus", "Finish your first focus session.", f -> f.sessions() >= 1),
    FIRST_TASK("First tick", "Complete your first task.", f -> f.tasksCompleted() >= 1),
    STREAK_3("On a roll", "Reach a 3-day streak.", f -> f.longestStreak() >= 3),
    STREAK_7("Week strong", "Reach a 7-day streak.", f -> f.longestStreak() >= 7),
    STREAK_30("Habit formed", "Reach a 30-day streak.", f -> f.longestStreak() >= 30),
    DEEP_DAY("Deep day", "Focus for 4 hours in one day.", f -> f.bestDayMinutes() >= 240),
    FOCUS_10H("Ten hours", "Focus for 10 hours in total.", f -> f.focusMinutes() >= 600),
    FOCUS_50H("Fifty hours", "Focus for 50 hours in total.", f -> f.focusMinutes() >= 3_000),
    FOCUS_100H("Hundred hours", "Focus for 100 hours in total.", f -> f.focusMinutes() >= 6_000),
    TASKS_25("Getting it done", "Complete 25 tasks.", f -> f.tasksCompleted() >= 25),
    TASKS_100("Finisher", "Complete 100 tasks.", f -> f.tasksCompleted() >= 100),
    LEVEL_5("Level 5", "Reach level 5.", f -> f.level() >= 5),
    LEVEL_10("Level 10", "Reach level 10.", f -> f.level() >= 10);

    private final String title;
    private final String description;
    private final Predicate<Facts> rule;

    Badge(String title, String description, Predicate<Facts> rule) {
        this.title = title;
        this.description = description;
        this.rule = rule;
    }

    public String title() { return title; }
    public String description() { return description; }

    public boolean earnedBy(Facts facts) {
        return rule.test(facts);
    }

    /** Everything the rules look at, for one user. */
    public record Facts(int sessions, int focusMinutes, int tasksCompleted, int bestDayMinutes, int longestStreak,
            int level) {}
}
