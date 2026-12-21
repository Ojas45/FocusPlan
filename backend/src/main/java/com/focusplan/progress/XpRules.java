package com.focusplan.progress;

/** How XP is earned. The V8 migration backfilled history with the same numbers. */
public final class XpRules {

    private XpRules() {}

    /** One XP per focused minute, up to this many per session. */
    public static final int SESSION_MAX = 120;
    public static final int TASK = 10;
    public static final int TASK_HIGH_PRIORITY = 15;
    /** For each day that reaches the streak threshold. */
    public static final int STREAK_DAY = 20;

    public static int forSession(int focusedSeconds) {
        return Math.min(focusedSeconds / 60, SESSION_MAX);
    }

    public static int forTask(String priority) {
        return "HIGH".equals(priority) ? TASK_HIGH_PRIORITY : TASK;
    }
}
