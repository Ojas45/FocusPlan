package com.focusplan.scheduling;

import com.focusplan.planner.Task;
import com.focusplan.planner.TaskRepository;
import com.focusplan.planner.TimeBlock;
import com.focusplan.planner.TimeBlockRepository;
import com.focusplan.scheduling.AutoScheduler.Interval;
import com.focusplan.scheduling.AutoScheduler.Result;
import com.focusplan.scheduling.AutoScheduler.TaskInput;
import com.focusplan.scheduling.SchedulingDtos.PlacedBlock;
import com.focusplan.scheduling.SchedulingDtos.ScheduleRequest;
import com.focusplan.scheduling.SchedulingDtos.ScheduleResult;
import com.focusplan.scheduling.SchedulingDtos.SettingsRequest;
import com.focusplan.scheduling.SchedulingDtos.SettingsView;
import com.focusplan.scheduling.SchedulingDtos.UnplacedTask;
import com.focusplan.common.error.BadRequestException;
import com.focusplan.user.UserService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs {@link AutoScheduler} against a user's calendar. Blocks it placed are marked {@code auto}; each run replaces
 * the auto blocks that haven't started yet and the missed ones (ended, task still to do), so running it again, or
 * after a task was missed, re-plans the rest. Blocks the user made or edited, and auto blocks under way, stay.
 */
@Service
public class SchedulingService {

    /** Runs for one user never interleave, across instances too. */
    private static final String LOCK_SQL = "SELECT pg_advisory_xact_lock(hashtextextended(CAST(:key AS text), 0))";
    private static final int MAX_TASKS = 200;

    private final TaskRepository tasks;
    private final TimeBlockRepository blocks;
    private final PlannerSettingsRepository settingsRepo;
    private final SchedulerProperties defaults;
    private final UserService users;
    private final JdbcClient jdbc;
    private final Clock clock;

    public SchedulingService(TaskRepository tasks, TimeBlockRepository blocks, PlannerSettingsRepository settingsRepo,
            SchedulerProperties defaults, UserService users, JdbcClient jdbc, Clock clock) {
        this.tasks = tasks;
        this.blocks = blocks;
        this.settingsRepo = settingsRepo;
        this.defaults = defaults;
        this.users = users;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SettingsView settings(UUID userId) {
        return settingsRepo.findById(userId)
                .map(s -> new SettingsView(s.getDailyFocusLimitMinutes(), s.getWorkStart(), s.getWorkEnd(),
                        s.isWeeklyReview()))
                .orElseGet(() -> new SettingsView(defaults.dailyFocusLimitMinutes(), defaults.workStart(),
                        defaults.workEnd(), false));
    }

    @Transactional
    public SettingsView updateSettings(UUID userId, SettingsRequest request) {
        if (!request.workEnd().isAfter(request.workStart())) {
            throw new BadRequestException("The working day must end after it starts");
        }
        PlannerSettings settings = settingsRepo.findById(userId).orElseGet(() -> new PlannerSettings(userId));
        settings.update(request.dailyFocusLimitMinutes(), request.workStart(), request.workEnd(),
                request.weeklyReview(), clock.instant());
        settingsRepo.save(settings);
        return settings(userId);
    }

    @Transactional
    public ScheduleResult schedule(UUID userId, ScheduleRequest request) {
        jdbc.sql(LOCK_SQL).param("key", "schedule:" + userId).query().singleValue();

        ZoneId zone = users.zoneOf(userId);
        Instant now = clock.instant();
        LocalDate today = now.atZone(zone).toLocalDate();
        int days = request.days() != null ? request.days() : defaults.horizonDays();
        LocalDate last = today.plusDays(days - 1L);
        boolean apply = !Boolean.TRUE.equals(request.dryRun());
        SettingsView settings = settings(userId);

        List<TimeBlock> replaceable = new ArrayList<>(blocks.findReplaceableAuto(userId, now));
        // An auto block under way (started, not ended) is kept: you're probably working on it.
        replaceable.removeIf(b -> b.getStartAt().isBefore(now) && b.getEndAt().isAfter(now));
        Set<UUID> replaceableIds = new HashSet<>();
        replaceable.forEach(b -> replaceableIds.add(b.getId()));

        List<Interval> busy = new ArrayList<>();
        List<Interval> planned = new ArrayList<>();
        List<Interval> preferred = new ArrayList<>();
        Set<UUID> alreadyPlanned = new HashSet<>();
        for (TimeBlock b : blocks.findOverlapping(userId, today.atStartOfDay(zone).toInstant(),
                last.plusDays(1).atStartOfDay(zone).toInstant())) {
            if (replaceableIds.contains(b.getId())) continue;
            Interval interval = new Interval(b.getStartAt(), b.getEndAt());
            switch (b.getKind()) {
                case BUSY -> busy.add(interval);
                case PREFERRED -> preferred.add(interval);
                case PLAN -> {
                    planned.add(interval);
                    if (b.getTaskId() != null && b.getEndAt().isAfter(now)) alreadyPlanned.add(b.getTaskId());
                }
            }
        }

        Map<UUID, Task> byId = new HashMap<>();
        List<TaskInput> inputs = new ArrayList<>();
        for (Task t : tasks.findTodoUpTo(userId, last)) {
            if (alreadyPlanned.contains(t.getId()) || inputs.size() >= MAX_TASKS) continue;
            byId.put(t.getId(), t);
            inputs.add(new TaskInput(t.getId(), t.getTitle(), t.getEstimatedMinutes(), t.getPriority(),
                    t.getDeadline(), t.getPlannedDate(), t.getPosition()));
        }

        Result result = AutoScheduler.schedule(new AutoScheduler.Input(zone, now, today, last, inputs, busy, planned,
                preferred, new AutoScheduler.Settings(settings.dailyFocusLimitMinutes(), settings.workStart(),
                        settings.workEnd(), defaults.minChunkMinutes(), defaults.defaultTaskMinutes())));

        if (apply) {
            blocks.deleteAll(replaceable);
            blocks.flush();
            Set<UUID> moved = new HashSet<>();
            for (AutoScheduler.Placement p : result.placements()) {
                blocks.save(TimeBlock.scheduled(userId, p.title(), p.start(), p.end(), p.taskId(), now));
                // A task's day becomes the day its first piece is planned on.
                if (moved.add(p.taskId())) {
                    Task task = byId.get(p.taskId());
                    LocalDate day = p.start().atZone(zone).toLocalDate();
                    if (!day.equals(task.getPlannedDate())) {
                        task.moveTo(day, tasks.nextPosition(userId, day), now);
                    }
                }
            }
        }

        return new ScheduleResult(today, last, apply,
                result.placements().stream().map(p -> new PlacedBlock(p.taskId(), p.title(), p.start(), p.end())).toList(),
                result.unplaced().stream().map(u -> new UnplacedTask(u.taskId(), u.title(), u.minutesLeft())).toList(),
                result.lateTaskIds(), replaceable.size(), settings.dailyFocusLimitMinutes());
    }

    /** Users with a missed auto block: one that ended, for a task still to do. */
    @Transactional(readOnly = true)
    public List<UUID> usersWithMissedBlocks() {
        return jdbc.sql("""
                SELECT DISTINCT b.user_id
                  FROM time_blocks b
                  JOIN tasks t ON t.id = b.task_id
                 WHERE b.auto AND b.end_at <= :now AND t.status = 'TODO'
                """)
                .param("now", java.sql.Timestamp.from(clock.instant()))
                .query(UUID.class)
                .list();
    }
}
