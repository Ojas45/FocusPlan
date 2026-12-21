package com.focusplan.scheduling;

import com.focusplan.planner.TaskPriority;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;

/**
 * Places tasks into free time. Pure: no clock, database or Spring, so every edge case is unit-testable.
 *
 * <h2>Rules</h2>
 * <ul>
 *   <li><b>Order.</b> Tasks come off a priority queue: earliest deadline first (no deadline last), then HIGH before
 *       MEDIUM before LOW, then planned date and position. Each task is placed as early as it can go before the next
 *       one is considered (greedy).</li>
 *   <li><b>Free time</b> on a day is its working hours plus any PREFERRED blocks, minus BUSY blocks, minus time
 *       already planned, minus anything before {@code now}. PREFERRED time is filled before the rest of the day.</li>
 *   <li><b>Daily focus limit.</b> Planned focus (existing PLAN blocks plus new placements) never exceeds the limit on
 *       any local day.</li>
 *   <li><b>Whole first.</b> A task goes into one slot when one fits it that day; otherwise it is split into pieces of
 *       at least {@code minChunkMinutes} (a remainder shorter than that is never left over), continuing on later
 *       days if needed.</li>
 *   <li><b>Never before its planned date</b>: a task dated in the future isn't pulled earlier; an overdue one may go
 *       from the first day on.</li>
 *   <li>What doesn't fit by the last day is reported, not dropped silently, and so is a task placed after its
 *       deadline.</li>
 * </ul>
 */
public final class AutoScheduler {

    public record Settings(int dailyLimitMinutes, LocalTime workStart, LocalTime workEnd, int minChunkMinutes,
            int defaultTaskMinutes) {

        public Settings {
            if (dailyLimitMinutes < 1) throw new IllegalArgumentException("dailyLimitMinutes must be positive");
            if (!workEnd.isAfter(workStart)) throw new IllegalArgumentException("workEnd must be after workStart");
            if (minChunkMinutes < 1) throw new IllegalArgumentException("minChunkMinutes must be positive");
            if (defaultTaskMinutes < 1) throw new IllegalArgumentException("defaultTaskMinutes must be positive");
        }
    }

    /** {@code estimatedMinutes} null means "use the default". */
    public record TaskInput(UUID id, String title, Integer estimatedMinutes, TaskPriority priority,
            LocalDate deadline, LocalDate plannedDate, int position) {}

    public record Interval(Instant start, Instant end) {

        public Interval {
            if (end.isBefore(start)) throw new IllegalArgumentException("Interval ends before it starts");
        }

        long minutes() {
            return Duration.between(start, end).toMinutes();
        }
    }

    /**
     * @param busy      unavailable time (BUSY blocks)
     * @param planned   focus already planned (PLAN blocks kept); unavailable, and counted toward each day's limit
     * @param preferred PREFERRED blocks
     */
    public record Input(ZoneId zone, Instant now, LocalDate firstDay, LocalDate lastDay, List<TaskInput> tasks,
            List<Interval> busy, List<Interval> planned, List<Interval> preferred, Settings settings) {}

    public record Placement(UUID taskId, String title, Instant start, Instant end) {}

    public record Unplaced(UUID taskId, String title, int minutesLeft) {}

    /**
     * @param placements  in the order they were made (by task, then time)
     * @param unplaced    tasks with time left over after the last day (some may be partly placed)
     * @param lateTaskIds tasks with time placed after their deadline day
     */
    public record Result(List<Placement> placements, List<Unplaced> unplaced, List<UUID> lateTaskIds) {}

    static final Comparator<TaskInput> ORDER = Comparator
            .comparing(TaskInput::deadline, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(TaskInput::priority)
            .thenComparing(TaskInput::plannedDate)
            .thenComparingInt(TaskInput::position)
            .thenComparing(TaskInput::id);

    private AutoScheduler() {}

    public static Result schedule(Input in) {
        if (in.lastDay().isBefore(in.firstDay())) {
            return new Result(List.of(), List.of(), List.of());
        }
        Settings s = in.settings();
        Instant earliest = roundUpToFiveMinutes(in.now());
        List<Interval> blocked = new ArrayList<>(in.busy());
        blocked.addAll(in.planned());

        Map<LocalDate, Day> days = new LinkedHashMap<>();
        for (LocalDate d = in.firstDay(); !d.isAfter(in.lastDay()); d = d.plusDays(1)) {
            days.put(d, new Day(d, in.zone(), s, earliest, blocked, in.preferred()));
        }
        for (Interval p : in.planned()) {
            Day day = days.get(p.start().atZone(in.zone()).toLocalDate());
            if (day != null) day.used += p.minutes();
        }

        PriorityQueue<TaskInput> queue = new PriorityQueue<>(ORDER);
        queue.addAll(in.tasks());

        List<Placement> placements = new ArrayList<>();
        List<Unplaced> unplaced = new ArrayList<>();
        List<UUID> late = new ArrayList<>();
        while (!queue.isEmpty()) {
            TaskInput task = queue.poll();
            long remaining = task.estimatedMinutes() != null && task.estimatedMinutes() > 0
                    ? task.estimatedMinutes() : s.defaultTaskMinutes();
            boolean isLate = false;
            LocalDate start = task.plannedDate().isAfter(in.firstDay()) ? task.plannedDate() : in.firstDay();
            for (LocalDate d = start; remaining > 0 && !d.isAfter(in.lastDay()); d = d.plusDays(1)) {
                Day day = days.get(d);
                List<Interval> pieces = day.take(remaining, s.dailyLimitMinutes(), s.minChunkMinutes());
                for (Interval piece : pieces) {
                    placements.add(new Placement(task.id(), task.title(), piece.start(), piece.end()));
                    remaining -= piece.minutes();
                    if (task.deadline() != null && d.isAfter(task.deadline())) isLate = true;
                }
            }
            if (remaining > 0) unplaced.add(new Unplaced(task.id(), task.title(), (int) remaining));
            if (isLate) late.add(task.id());
        }
        return new Result(placements, unplaced, late);
    }

    static Instant roundUpToFiveMinutes(Instant t) {
        long step = Duration.ofMinutes(5).toMillis();
        long ms = t.toEpochMilli();
        return Instant.ofEpochMilli(Math.ceilDiv(ms, step) * step);
    }

    /** A local day's free slots (preferred ones first) and the focus minutes already planned on it. */
    private static final class Day {

        private final List<Interval> slots = new ArrayList<>();
        long used;

        Day(LocalDate date, ZoneId zone, Settings s, Instant earliest, List<Interval> blocked,
                List<Interval> preferred) {
            Instant dayStart = date.atStartOfDay(zone).toInstant();
            Instant dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant();
            // atZone resolves DST gaps forward and overlaps to the earlier offset.
            Interval work = new Interval(date.atTime(s.workStart()).atZone(zone).toInstant(),
                    date.atTime(s.workEnd()).atZone(zone).toInstant());

            List<Interval> unavailable = new ArrayList<>(blocked);
            unavailable.add(new Interval(Instant.MIN, max(earliest, dayStart)));
            unavailable.add(new Interval(dayEnd, Instant.MAX));

            List<Interval> pref = clip(preferred, dayStart, dayEnd);
            slots.addAll(subtract(merge(pref), unavailable));
            List<Interval> rest = new ArrayList<>(unavailable);
            rest.addAll(pref);
            slots.addAll(subtract(List.of(work), rest));
        }

        /**
         * Takes up to {@code wanted} minutes from today's slots, within the daily limit, as whole as possible:
         * the first slot (in preference order) that fits everything still allowed today, otherwise pieces of at
         * least {@code minChunk} minutes in slot order.
         */
        List<Interval> take(long wanted, int dailyLimit, int minChunk) {
            long allowed = Math.min(wanted, dailyLimit - used);
            if (allowed <= 0) return List.of();
            for (int i = 0; i < slots.size(); i++) {
                if (slots.get(i).minutes() >= allowed && fitsWithoutSliver(wanted, allowed, minChunk)) {
                    return List.of(cut(i, allowed));
                }
            }
            List<Interval> pieces = new ArrayList<>();
            long left = wanted;
            for (int i = 0; i < slots.size() && left > 0; i++) {
                long room = Math.min(slots.get(i).minutes(), dailyLimit - used);
                long piece = Math.min(left, room);
                // Never leave a remainder shorter than a chunk: give some back so the rest stays workable.
                if (piece < left && left - piece < minChunk) piece = left - minChunk;
                if (piece < Math.min(minChunk, left)) continue;
                pieces.add(cut(i, piece));
                left -= piece;
                if (slots.get(i).minutes() <= 0) {
                    slots.remove(i);
                    i--;
                }
            }
            slots.removeIf(slot -> slot.minutes() <= 0);
            return pieces;
        }

        private static boolean fitsWithoutSliver(long wanted, long allowed, int minChunk) {
            long leftover = wanted - allowed;
            return leftover == 0 || leftover >= minChunk;
        }

        /** Takes {@code minutes} from the start of slot {@code i}. */
        private Interval cut(int i, long minutes) {
            Interval slot = slots.get(i);
            Instant end = slot.start().plus(Duration.ofMinutes(minutes));
            slots.set(i, new Interval(end, slot.end()));
            used += minutes;
            return new Interval(slot.start(), end);
        }
    }

    static List<Interval> clip(List<Interval> intervals, Instant from, Instant to) {
        List<Interval> out = new ArrayList<>();
        for (Interval i : intervals) {
            Instant s = max(i.start(), from);
            Instant e = min(i.end(), to);
            if (s.isBefore(e)) out.add(new Interval(s, e));
        }
        return out;
    }

    /** Sorted, with overlapping and touching intervals joined. */
    static List<Interval> merge(List<Interval> intervals) {
        List<Interval> sorted = new ArrayList<>(intervals);
        sorted.removeIf(i -> !i.start().isBefore(i.end()));
        sorted.sort(Comparator.comparing(Interval::start));
        List<Interval> out = new ArrayList<>();
        for (Interval i : sorted) {
            if (!out.isEmpty() && !i.start().isAfter(out.getLast().end())) {
                Interval last = out.removeLast();
                out.add(new Interval(last.start(), max(last.end(), i.end())));
            } else {
                out.add(i);
            }
        }
        return out;
    }

    /** {@code from} minus every interval in {@code minus}, as sorted pieces of at least a minute. */
    static List<Interval> subtract(List<Interval> from, List<Interval> minus) {
        List<Interval> holes = merge(minus);
        List<Interval> out = new ArrayList<>();
        for (Interval base : merge(from)) {
            Instant cursor = base.start();
            for (Interval h : holes) {
                if (!h.end().isAfter(cursor) || !h.start().isBefore(base.end())) continue;
                if (h.start().isAfter(cursor)) out.add(new Interval(cursor, h.start()));
                cursor = max(cursor, h.end());
                if (!cursor.isBefore(base.end())) break;
            }
            if (cursor.isBefore(base.end())) out.add(new Interval(cursor, base.end()));
        }
        out.removeIf(i -> i.minutes() < 1);
        return out;
    }

    private static Instant max(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}
