package com.focusplan.scheduling;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public final class SchedulingDtos {

    private SchedulingDtos() {}

    public record SettingsView(int dailyFocusLimitMinutes, @JsonFormat(pattern = "HH:mm") LocalTime workStart,
            @JsonFormat(pattern = "HH:mm") LocalTime workEnd, boolean weeklyReview) {}

    public record SettingsRequest(
            @NotNull @Min(30) @Max(720) Integer dailyFocusLimitMinutes,
            @NotNull @JsonFormat(pattern = "HH:mm") LocalTime workStart,
            @NotNull @JsonFormat(pattern = "HH:mm") LocalTime workEnd,
            @NotNull Boolean weeklyReview) {}

    /**
     * @param days   how many days to plan, today included (default from settings, 1..14)
     * @param dryRun true = only show what would happen
     */
    public record ScheduleRequest(@Min(1) @Max(14) Integer days, Boolean dryRun) {}

    public record PlacedBlock(UUID taskId, String title, Instant startAt, Instant endAt) {}

    public record UnplacedTask(UUID taskId, String title, int minutesLeft) {}

    /**
     * @param removedBlocks auto-placed blocks taken away to be placed again (missed ones and future ones)
     * @param lateTaskIds   tasks with time placed after their deadline
     */
    public record ScheduleResult(LocalDate from, LocalDate to, boolean applied, List<PlacedBlock> blocks,
            List<UnplacedTask> unplaced, List<UUID> lateTaskIds, int removedBlocks, int dailyFocusLimitMinutes) {}
}
