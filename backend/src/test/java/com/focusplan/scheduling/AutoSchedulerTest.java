package com.focusplan.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.focusplan.planner.TaskPriority;
import com.focusplan.scheduling.AutoScheduler.Input;
import com.focusplan.scheduling.AutoScheduler.Interval;
import com.focusplan.scheduling.AutoScheduler.Placement;
import com.focusplan.scheduling.AutoScheduler.Result;
import com.focusplan.scheduling.AutoScheduler.Settings;
import com.focusplan.scheduling.AutoScheduler.TaskInput;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class AutoSchedulerTest {

    private static final ZoneId UTC = ZoneOffset.UTC;
    private static final LocalDate DAY1 = LocalDate.of(2027, 3, 1);
    private static final LocalDate DAY2 = DAY1.plusDays(1);
    private static final LocalDate DAY3 = DAY1.plusDays(2);
    private static final Settings DEFAULTS = new Settings(240, LocalTime.of(9, 0), LocalTime.of(18, 0), 25, 30);

    /** A builder so each test states only what it's about. */
    private static final class Scenario {
        ZoneId zone = UTC;
        Instant now = DAY1.atStartOfDay(UTC).toInstant();
        LocalDate first = DAY1;
        LocalDate last = DAY3;
        Settings settings = DEFAULTS;
        final List<TaskInput> tasks = new ArrayList<>();
        final List<Interval> busy = new ArrayList<>();
        final List<Interval> planned = new ArrayList<>();
        final List<Interval> preferred = new ArrayList<>();
        final Map<String, UUID> ids = new HashMap<>();

        Scenario task(String title, Integer minutes) {
            return task(title, minutes, TaskPriority.MEDIUM, null, DAY1);
        }

        Scenario task(String title, Integer minutes, TaskPriority priority, LocalDate deadline, LocalDate planned) {
            UUID id = UUID.nameUUIDFromBytes(title.getBytes());
            ids.put(title, id);
            tasks.add(new TaskInput(id, title, minutes, priority, deadline, planned, tasks.size()));
            return this;
        }

        Result run() {
            return AutoScheduler.schedule(new Input(zone, now, first, last, tasks, busy, planned, preferred, settings));
        }

        Instant at(LocalDate day, int hour, int minute) {
            return LocalDateTime.of(day, LocalTime.of(hour, minute)).atZone(zone).toInstant();
        }

        Interval span(LocalDate day, int h1, int m1, int h2, int m2) {
            return new Interval(at(day, h1, m1), at(day, h2, m2));
        }
    }

    private static List<String> titles(Result r) {
        return r.placements().stream().map(Placement::title).distinct().toList();
    }

    private static List<Placement> of(Result r, String title) {
        return r.placements().stream().filter(p -> p.title().equals(title)).toList();
    }

    private static long minutes(Placement p) {
        return Duration.between(p.start(), p.end()).toMinutes();
    }

    private static Map<LocalDate, Long> minutesPerDay(Result r, ZoneId zone) {
        Map<LocalDate, Long> out = new HashMap<>();
        r.placements().forEach(p -> out.merge(p.start().atZone(zone).toLocalDate(), minutes(p), Long::sum));
        return out;
    }

    @Test
    void nothingToPlaceGivesAnEmptyResult() {
        Result r = new Scenario().run();
        assertThat(r.placements()).isEmpty();
        assertThat(r.unplaced()).isEmpty();
        assertThat(r.lateTaskIds()).isEmpty();
    }

    @Test
    void aLastDayBeforeTheFirstPlacesNothing() {
        Scenario s = new Scenario().task("Write", 60);
        s.last = DAY1.minusDays(1);
        assertThat(s.run().placements()).isEmpty();
    }

    @Test
    void aTaskGoesAtTheStartOfTheWorkingDay() {
        Scenario s = new Scenario().task("Write", 60);
        Result r = s.run();
        assertThat(r.placements()).containsExactly(
                new Placement(s.ids.get("Write"), "Write", s.at(DAY1, 9, 0), s.at(DAY1, 10, 0)));
    }

    @Test
    void aTaskWithoutAnEstimateGetsTheDefaultLength() {
        Scenario s = new Scenario().task("Untimed", null);
        assertThat(minutes(s.run().placements().getFirst())).isEqualTo(30);
    }

    @Nested
    class Order {

        @Test
        void earliestDeadlineFirstThenPriorityThenNoDeadlineByPriority() {
            Scenario s = new Scenario()
                    .task("Low, due day 2", 30, TaskPriority.LOW, DAY2, DAY1)
                    .task("High, no deadline", 30, TaskPriority.HIGH, null, DAY1)
                    .task("High, due day 3", 30, TaskPriority.HIGH, DAY3, DAY1)
                    .task("Medium, no deadline", 30, TaskPriority.MEDIUM, null, DAY1)
                    .task("Medium, due day 3", 30, TaskPriority.MEDIUM, DAY3, DAY1);
            assertThat(titles(s.run())).containsExactly("Low, due day 2", "High, due day 3", "Medium, due day 3",
                    "High, no deadline", "Medium, no deadline");
        }

        @Test
        void equalTasksKeepTheirPlannedDateAndPositionOrder() {
            Scenario s = new Scenario().task("First", 30).task("Second", 30).task("Third", 30);
            List<Placement> p = s.run().placements();
            assertThat(titles(s.run())).containsExactly("First", "Second", "Third");
            assertThat(p.get(1).start()).isEqualTo(p.get(0).end());
        }

        @Test
        void sameInputGivesTheSameResult() {
            Scenario s = new Scenario().task("A", 50).task("B", 70, TaskPriority.HIGH, DAY2, DAY1).task("C", 20);
            assertThat(s.run()).isEqualTo(s.run());
        }
    }

    @Nested
    class FreeTime {

        @Test
        void busyTimeIsSkipped() {
            Scenario s = new Scenario().task("Write", 60);
            s.busy.add(s.span(DAY1, 9, 0, 10, 30));
            assertThat(s.run().placements().getFirst().start()).isEqualTo(s.at(DAY1, 10, 30));
        }

        @Test
        void overlappingAndTouchingBusyBlocksAreJoined() {
            Scenario s = new Scenario().task("Write", 30);
            s.busy.add(s.span(DAY1, 9, 0, 10, 0));
            s.busy.add(s.span(DAY1, 9, 30, 11, 0));
            s.busy.add(s.span(DAY1, 11, 0, 11, 20));
            assertThat(s.run().placements().getFirst().start()).isEqualTo(s.at(DAY1, 11, 20));
        }

        @Test
        void nothingIsPlacedBeforeNowRoundedUpToFiveMinutes() {
            Scenario s = new Scenario().task("Write", 30);
            s.now = s.at(DAY1, 13, 2).plusSeconds(17);
            assertThat(s.run().placements().getFirst().start()).isEqualTo(s.at(DAY1, 13, 5));
        }

        @Test
        void afterWorkingHoursTodayTheTaskGoesTomorrow() {
            Scenario s = new Scenario().task("Write", 30);
            s.now = s.at(DAY1, 17, 50);
            assertThat(s.run().placements().getFirst().start()).isEqualTo(s.at(DAY2, 9, 0));
        }

        @Test
        void preferredTimeIsFilledFirst() {
            Scenario s = new Scenario().task("Deep work", 60);
            s.preferred.add(s.span(DAY1, 14, 0, 16, 0));
            assertThat(s.run().placements().getFirst().start()).isEqualTo(s.at(DAY1, 14, 0));
        }

        @Test
        void preferredTimeOutsideWorkingHoursCounts() {
            Scenario s = new Scenario().task("Early run", 45);
            s.preferred.add(s.span(DAY1, 6, 30, 8, 0));
            Placement p = s.run().placements().getFirst();
            assertThat(p.start()).isEqualTo(s.at(DAY1, 6, 30));
            assertThat(p.end()).isEqualTo(s.at(DAY1, 7, 15));
        }

        @Test
        void busyTimeBeatsPreferredTime() {
            Scenario s = new Scenario().task("Write", 30);
            s.preferred.add(s.span(DAY1, 14, 0, 15, 0));
            s.busy.add(s.span(DAY1, 14, 0, 14, 45));
            assertThat(s.run().placements().getFirst().start()).as("only 15 preferred minutes are left")
                    .isEqualTo(s.at(DAY1, 9, 0));
        }

        @Test
        void aTaskThatDoesNotFitThePreferredSlotGoesWholeElsewhere() {
            Scenario s = new Scenario().task("Short", 60).task("Long", 90);
            s.preferred.add(s.span(DAY1, 14, 0, 16, 0));
            Result r = s.run();
            assertThat(of(r, "Short")).singleElement().extracting(Placement::start).isEqualTo(s.at(DAY1, 14, 0));
            assertThat(of(r, "Long")).as("not split between the 60 preferred minutes left and the morning")
                    .singleElement().extracting(Placement::start).isEqualTo(s.at(DAY1, 9, 0));
        }

        @Test
        void existingPlannedBlocksAreNotDoubleBooked() {
            Scenario s = new Scenario().task("Write", 60);
            s.planned.add(s.span(DAY1, 9, 0, 10, 0));
            assertThat(s.run().placements().getFirst().start()).isEqualTo(s.at(DAY1, 10, 0));
        }
    }

    @Nested
    class DailyLimit {

        @Test
        void noDayGoesOverTheLimit() {
            Scenario s = new Scenario().task("A", 90).task("B", 90).task("C", 90).task("D", 90);
            s.settings = new Settings(120, LocalTime.of(9, 0), LocalTime.of(18, 0), 25, 30);
            Result r = s.run();
            assertThat(minutesPerDay(r, UTC).values()).allMatch(m -> m <= 120);
            assertThat(r.placements().stream().mapToLong(AutoSchedulerTest::minutes).sum()).isEqualTo(360);
        }

        @Test
        void plannedBlocksCountTowardTheLimit() {
            Scenario s = new Scenario().task("Write", 90);
            s.planned.add(s.span(DAY1, 9, 0, 12, 0));
            Result r = s.run();
            assertThat(of(r, "Write")).extracting(AutoSchedulerTest::minutes).containsExactly(60L, 30L);
            assertThat(of(r, "Write").get(1).start()).isEqualTo(s.at(DAY2, 9, 0));
        }

        @Test
        void aTaskLongerThanTheLimitSpreadsOverSeveralDays() {
            Scenario s = new Scenario().task("Thesis chapter", 600);
            Result r = s.run();
            assertThat(of(r, "Thesis chapter")).extracting(AutoSchedulerTest::minutes).containsExactly(240L, 240L, 120L);
            assertThat(r.unplaced()).isEmpty();
        }

        @Test
        void aRemainderShorterThanAChunkIsNeverLeftOver() {
            Scenario s = new Scenario().task("Write", 110);
            s.settings = new Settings(100, LocalTime.of(9, 0), LocalTime.of(18, 0), 25, 30);
            assertThat(of(s.run(), "Write")).extracting(AutoSchedulerTest::minutes).containsExactly(85L, 25L);
        }

        @Test
        void aFullDayIsSkipped() {
            Scenario s = new Scenario().task("Write", 30);
            s.planned.add(s.span(DAY1, 9, 0, 13, 0));
            assertThat(s.run().placements().getFirst().start()).isEqualTo(s.at(DAY2, 9, 0));
        }
    }

    @Nested
    class Splitting {

        @Test
        void aTaskIsSplitAroundBusyTimeWhenNoSlotFitsIt() {
            Scenario s = new Scenario().task("Write", 100);
            s.busy.add(s.span(DAY1, 10, 0, 17, 0));
            assertThat(of(s.run(), "Write")).containsExactly(
                    new Placement(s.ids.get("Write"), "Write", s.at(DAY1, 9, 0), s.at(DAY1, 10, 0)),
                    new Placement(s.ids.get("Write"), "Write", s.at(DAY1, 17, 0), s.at(DAY1, 17, 40)));
        }

        @Test
        void gapsShorterThanAChunkAreNotUsedForPieces() {
            Scenario s = new Scenario().task("Write", 60);
            s.busy.add(s.span(DAY1, 9, 20, 18, 0));
            s.last = DAY2;
            assertThat(of(s.run(), "Write")).singleElement().extracting(Placement::start)
                    .isEqualTo(s.at(DAY2, 9, 0));
        }

        @Test
        void aShortTaskMayUseAShortGap() {
            Scenario s = new Scenario().task("Email", 15);
            s.busy.add(s.span(DAY1, 9, 20, 18, 0));
            assertThat(s.run().placements().getFirst().start()).isEqualTo(s.at(DAY1, 9, 0));
        }
    }

    @Nested
    class Dates {

        @Test
        void aTaskIsNotPulledBeforeItsPlannedDate() {
            Scenario s = new Scenario().task("Later", 30, TaskPriority.HIGH, null, DAY3);
            assertThat(s.run().placements().getFirst().start()).isEqualTo(s.at(DAY3, 9, 0));
        }

        @Test
        void anOverdueTaskIsPlacedFromTheFirstDay() {
            Scenario s = new Scenario().task("Overdue", 30, TaskPriority.MEDIUM, null, DAY1.minusDays(4));
            assertThat(s.run().placements().getFirst().start()).isEqualTo(s.at(DAY1, 9, 0));
        }

        @Test
        void whatDoesNotFitByTheLastDayIsReported() {
            Scenario s = new Scenario().task("Huge", 1000);
            Result r = s.run();
            assertThat(r.unplaced()).singleElement().satisfies(u -> {
                assertThat(u.title()).isEqualTo("Huge");
                assertThat(u.minutesLeft()).isEqualTo(1000 - 3 * 240);
            });
        }

        @Test
        void aTaskWithNoFreeTimeAtAllIsUnplacedInFull() {
            Scenario s = new Scenario().task("Write", 30);
            s.busy.add(new Interval(s.at(DAY1, 0, 0), s.at(DAY3.plusDays(1), 0, 0)));
            Result r = s.run();
            assertThat(r.placements()).isEmpty();
            assertThat(r.unplaced()).singleElement().extracting(AutoScheduler.Unplaced::minutesLeft).isEqualTo(30);
        }

        @Test
        void aTaskPlacedAfterItsDeadlineIsFlaggedLate() {
            Scenario s = new Scenario().task("Due today", 60, TaskPriority.HIGH, DAY1, DAY1);
            s.busy.add(s.span(DAY1, 0, 0, 23, 59));
            Result r = s.run();
            assertThat(r.placements().getFirst().start()).isEqualTo(s.at(DAY2, 9, 0));
            assertThat(r.lateTaskIds()).containsExactly(s.ids.get("Due today"));
        }

        @Test
        void aTaskOnTimeIsNotFlagged() {
            Scenario s = new Scenario().task("Due day 2", 60, TaskPriority.HIGH, DAY2, DAY1);
            assertThat(s.run().lateTaskIds()).isEmpty();
        }
    }

    @Nested
    class TimeZones {

        @Test
        void workingHoursAreLocal() {
            Scenario s = new Scenario().task("Write", 30);
            s.zone = ZoneId.of("Asia/Kolkata");
            s.now = s.at(DAY1, 0, 0);
            assertThat(s.run().placements().getFirst().start()).isEqualTo(Instant.parse("2027-03-01T03:30:00Z"));
        }

        @Test
        void aWorkingDayStartingInADaylightSavingGapStartsAfterIt() {
            // Berlin skips 02:00-03:00 on 2027-03-28.
            Scenario s = new Scenario().task("Write", 30);
            s.zone = ZoneId.of("Europe/Berlin");
            s.first = LocalDate.of(2027, 3, 28);
            s.last = s.first;
            s.now = s.first.atStartOfDay(s.zone).toInstant();
            s.settings = new Settings(240, LocalTime.of(2, 30), LocalTime.of(6, 0), 25, 30);
            s.tasks.clear();
            s.task("Write", 30, TaskPriority.MEDIUM, null, s.first);
            assertThat(s.run().placements().getFirst().start()).isEqualTo(Instant.parse("2027-03-28T01:30:00Z"));
        }

        @Test
        void theDailyLimitUsesLocalDays() {
            // 23:00 UTC is already the next day in Tokyo.
            Scenario s = new Scenario().task("Write", 60);
            s.zone = ZoneId.of("Asia/Tokyo");
            s.now = s.at(DAY1, 0, 0);
            s.planned.add(new Interval(Instant.parse("2027-03-01T00:00:00Z"), Instant.parse("2027-03-01T04:00:00Z")));
            assertThat(s.run().placements().getFirst().start().atZone(s.zone).toLocalDate()).isEqualTo(DAY2);
        }
    }

    @Test
    void invalidSettingsAreRejected() {
        assertThatThrownBy(() -> new Settings(0, LocalTime.of(9, 0), LocalTime.of(18, 0), 25, 30))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Settings(240, LocalTime.of(18, 0), LocalTime.of(9, 0), 25, 30))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Nested
    class IntervalMath {

        private final Instant t0 = Instant.parse("2027-03-01T00:00:00Z");

        private Interval iv(int fromMinute, int toMinute) {
            return new Interval(t0.plusSeconds(fromMinute * 60L), t0.plusSeconds(toMinute * 60L));
        }

        @Test
        void mergeJoinsOverlapsAndDropsEmptyIntervals() {
            assertThat(AutoScheduler.merge(List.of(iv(30, 40), iv(0, 10), iv(5, 20), iv(20, 25), iv(50, 50))))
                    .containsExactly(iv(0, 25), iv(30, 40));
        }

        @Test
        void subtractCutsHolesAndDropsSlivers() {
            assertThat(AutoScheduler.subtract(List.of(iv(0, 100)), List.of(iv(10, 20), iv(50, 99))))
                    .containsExactly(iv(0, 10), iv(20, 50), iv(99, 100));
            Interval almostAll = new Interval(t0, t0.plusSeconds(100 * 60 - 30));
            assertThat(AutoScheduler.subtract(List.of(iv(0, 100)), List.of(almostAll))).as("30 seconds is a sliver")
                    .isEmpty();
            assertThat(AutoScheduler.subtract(List.of(iv(0, 100)), List.of(iv(0, 100)))).isEmpty();
            assertThat(AutoScheduler.subtract(List.of(iv(0, 100)), List.of())).containsExactly(iv(0, 100));
        }

        @Test
        void roundsUpToFiveMinutes() {
            assertThat(AutoScheduler.roundUpToFiveMinutes(t0)).isEqualTo(t0);
            assertThat(AutoScheduler.roundUpToFiveMinutes(t0.plusMillis(1))).isEqualTo(t0.plusSeconds(300));
        }
    }
}
