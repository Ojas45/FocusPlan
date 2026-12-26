package com.focusplan.telegram;

import static com.focusplan.telegram.StartRequestTest.task;
import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.TaskStatus;
import com.focusplan.stats.StatsDtos.StreakStats;
import com.focusplan.stats.StatsDtos.TodayStats;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class MessagesTest {

    private static TodayStats stats(int focus, int done, int total) {
        return new TodayStats(LocalDate.EPOCH, 0, 0, focus, 0, done, total);
    }

    @Test
    void todayNumbersOnlyWhatIsOpen() {
        String text = Messages.today(List.of(task("A", TaskStatus.DONE), task("B", TaskStatus.TODO),
                task("C", TaskStatus.SKIPPED), task("D", TaskStatus.TODO)), stats(85, 1, 3), "B, 5m of 25m");
        assertThat(text).isEqualTo("""
                Now: B, 5m of 25m

                To do today:
                1. B
                2. D

                Done:
                ✓ A

                Focused today: 1h 25m""");
    }

    @Test
    void todayCopesWithNothingAndWithALot() {
        assertThat(Messages.today(List.of(), stats(0, 0, 0), null)).startsWith("Nothing planned today.");
        List<TaskResponse> many = IntStream.range(0, 200).mapToObj(i -> task("x".repeat(300), TaskStatus.TODO)).toList();
        assertThat(Messages.today(many, stats(0, 0, 200), null)).contains("…and 180 more").hasSizeLessThan(4096);
    }

    @Test
    void checkInSaysWhatIsLeftForTheStreak() {
        List<TaskResponse> tasks = List.of(task("A", TaskStatus.DONE), task("B", TaskStatus.TODO));
        assertThat(Messages.checkIn(tasks, stats(10, 1, 2), new StreakStats(4, 9, 25, false, 0), "https://site.example"))
                .contains("Tasks done: 1 of 2", "Streak: 4 days. 15m more focus today keeps it going", "- B",
                        "https://site.example/planner").doesNotContain("- A");
        assertThat(Messages.checkIn(List.of(), stats(60, 0, 0), new StreakStats(1, 1, 25, true, 0), ""))
                .contains("Focused today: 1h\nStreak: 1 day, and today counts").doesNotContain("Tasks done", "Still open", "http");
    }

    @Test
    void masksEmails() {
        assertThat(Messages.maskEmail("ada@example.com")).isEqualTo("a***@example.com");
        assertThat(Messages.maskEmail("@")).isEqualTo("***");
    }
}
