package com.focusplan.progress;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Streaks with freeze tokens, as a pure function of the days that qualified (at least 25 focused minutes).
 *
 * <p>Replaying the days in order: every 7th day in a row earns a freeze token (at most {@link #MAX_TOKENS} held). When
 * the next qualifying day comes after a gap, tokens cover the missed days if there are enough; otherwise the streak
 * starts again at 1. Covered days keep the streak alive but don't add to it.
 *
 * <p>Today is still open: a streak whose last day was yesterday (or earlier, if tokens will cover the gap) is current.
 * Because the result depends only on the set of days, it doesn't matter in which order events arrive.
 */
public final class StreakCalculator {

    public static final int THRESHOLD_MINUTES = 25;
    public static final int EARN_EVERY_DAYS = 7;
    public static final int MAX_TOKENS = 2;

    private StreakCalculator() {}

    /**
     * @param current       days in the current streak (0 if it has ended)
     * @param longest       longest streak ever
     * @param freezeTokens  tokens left once the days missed so far are covered
     * @param freezesNeeded tokens that will be spent on days already missed, if today (or a later day) qualifies
     * @param todayCounts   whether today has already qualified
     */
    public record Streak(int current, int longest, int freezeTokens, int freezesNeeded, boolean todayCounts) {
        public static final Streak NONE = new Streak(0, 0, 0, 0, false);
    }

    /** @param days qualifying days, ascending, no duplicates */
    public static Streak compute(List<LocalDate> days, LocalDate today) {
        int run = 0;
        int longest = 0;
        int tokens = 0;
        LocalDate previous = null;
        for (LocalDate day : days) {
            if (day.isAfter(today)) {
                break;
            }
            if (previous == null) {
                run = 1;
            } else {
                int missed = (int) ChronoUnit.DAYS.between(previous, day) - 1;
                if (missed <= 0) {
                    run++;
                } else if (missed <= tokens) {
                    tokens -= missed;
                    run++;
                } else {
                    run = 1;
                }
            }
            if (run % EARN_EVERY_DAYS == 0 && tokens < MAX_TOKENS) {
                tokens++;
            }
            longest = Math.max(longest, run);
            previous = day;
        }
        if (previous == null) {
            return Streak.NONE;
        }
        if (previous.equals(today)) {
            return new Streak(run, longest, tokens, 0, true);
        }
        int missedSoFar = (int) ChronoUnit.DAYS.between(previous, today) - 1;
        if (missedSoFar <= tokens) {
            return new Streak(run, longest, tokens - missedSoFar, missedSoFar, false);
        }
        return new Streak(0, longest, tokens, 0, false);
    }

    /** Convenience for callers holding days in any order. */
    public static Streak computeUnsorted(List<LocalDate> days, LocalDate today) {
        List<LocalDate> sorted = new ArrayList<>(days);
        sorted.sort(null);
        return compute(sorted, today);
    }
}
