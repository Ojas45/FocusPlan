package com.focusplan.progress;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.progress.StreakCalculator.Streak;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class StreakCalculatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);

    private static List<LocalDate> run(LocalDate first, int days) {
        List<LocalDate> list = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            list.add(first.plusDays(i));
        }
        return list;
    }

    @Test
    void noDaysMeansNoStreak() {
        assertThat(StreakCalculator.compute(List.of(), TODAY)).isEqualTo(Streak.NONE);
    }

    @Test
    void consecutiveDaysEndingTodayCountAndTodayIsMarked() {
        Streak s = StreakCalculator.compute(run(TODAY.minusDays(2), 3), TODAY);
        assertThat(s.current()).isEqualTo(3);
        assertThat(s.longest()).isEqualTo(3);
        assertThat(s.todayCounts()).isTrue();
    }

    @Test
    void aStreakEndingYesterdayIsStillCurrentBecauseTodayIsOpen() {
        Streak s = StreakCalculator.compute(run(TODAY.minusDays(3), 3), TODAY);
        assertThat(s.current()).isEqualTo(3);
        assertThat(s.todayCounts()).isFalse();
        assertThat(s.freezesNeeded()).isZero();
    }

    @Test
    void aMissedDayWithoutTokensEndsTheStreak() {
        Streak s = StreakCalculator.compute(run(TODAY.minusDays(4), 3), TODAY); // last day was 2 days ago
        assertThat(s.current()).isZero();
        assertThat(s.longest()).isEqualTo(3);
    }

    @Test
    void sevenDaysInARowEarnATokenThatCoversOneMissedDay() {
        List<LocalDate> days = run(TODAY.minusDays(9), 7);    // Dec 12..18
        days.add(TODAY.minusDays(1));                           // Dec 20; Dec 19 missed
        Streak s = StreakCalculator.compute(days, TODAY);
        assertThat(s.current()).isEqualTo(8);                   // the frozen day keeps the streak but doesn't add
        assertThat(s.freezeTokens()).isZero();
        assertThat(s.longest()).isEqualTo(8);
    }

    @Test
    void aTokenKeepsTheStreakAliveWhileTodayIsStillOpen() {
        Streak s = StreakCalculator.compute(run(TODAY.minusDays(8), 7), TODAY); // last day 2 days ago, 1 token
        assertThat(s.current()).isEqualTo(7);
        assertThat(s.freezesNeeded()).isEqualTo(1);
        assertThat(s.freezeTokens()).isZero();
    }

    @Test
    void tokensAreCappedAtTwo() {
        Streak s = StreakCalculator.compute(run(TODAY.minusDays(27), 28), TODAY); // 4 weeks: would be 4 tokens
        assertThat(s.current()).isEqualTo(28);
        assertThat(s.freezeTokens()).isEqualTo(StreakCalculator.MAX_TOKENS);
    }

    @Test
    void aGapLongerThanTheTokensRestartsAtOne() {
        List<LocalDate> days = run(TODAY.minusDays(20), 7); // 1 token
        days.add(TODAY);                                     // 13 days missed
        Streak s = StreakCalculator.compute(days, TODAY);
        assertThat(s.current()).isEqualTo(1);
        assertThat(s.longest()).isEqualTo(7);
    }

    @Test
    void levelsStartAtFiftyTimesNTimesNMinusOne() {
        assertThat(Levels.levelFor(0)).isEqualTo(1);
        assertThat(Levels.levelFor(99)).isEqualTo(1);
        assertThat(Levels.levelFor(100)).isEqualTo(2);
        assertThat(Levels.levelFor(299)).isEqualTo(2);
        assertThat(Levels.levelFor(1_000)).isEqualTo(5);
        assertThat(Levels.xpForLevel(10)).isEqualTo(4_500);
    }

    @Test
    void sessionXpIsOnePerMinuteCappedAtTwoHours() {
        assertThat(XpRules.forSession(59)).isZero();
        assertThat(XpRules.forSession(25 * 60)).isEqualTo(25);
        assertThat(XpRules.forSession(5 * 3600)).isEqualTo(XpRules.SESSION_MAX);
    }
}
