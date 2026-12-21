package com.focusplan.rooms;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class RoomDtos {

    private RoomDtos() {}

    public record CreateRoomRequest(@NotBlank @Size(max = 80) String name) {}

    public record JoinRoomRequest(@NotBlank @Size(max = 32) String inviteCode) {}

    public record StartTimerRequest(
            @NotNull @Min(1) @Max(120) Integer focusMinutes,
            @NotNull @Min(1) @Max(60) Integer breakMinutes,
            @NotNull @Min(1) @Max(12) Integer rounds) {}

    /** A room in the user's list. */
    public record RoomSummary(UUID id, String name, boolean owner, int memberCount) {}

    /**
     * What a member is doing right now, as of {@code serverTime}. While FOCUSING the client counts
     * {@code remainingSeconds} down from the moment it received this.
     */
    public record PresenceView(
            String status, String taskTitle, Integer plannedMinutes, Integer remainingSeconds, int focusedSeconds,
            Instant serverTime) {}

    public record MemberView(UUID userId, String name, boolean owner, boolean online, PresenceView presence) {}

    public record LeaderboardEntry(UUID userId, String name, int focusMinutes) {}

    /** Completed focus per member for the room's week (Monday to Sunday in the room's time zone). */
    public record Leaderboard(LocalDate weekStart, List<LeaderboardEntry> entries) {}

    /**
     * The room's shared timer, as of {@code serverTime}. {@code phase} is FOCUS or BREAK; clients count
     * {@code remainingSeconds} down locally and re-sync on every timer event.
     */
    public record TimerView(
            String phase, int round, int rounds, int focusMinutes, int breakMinutes,
            Instant phaseStartedAt, Instant phaseEndsAt, int remainingSeconds, boolean paused, List<UUID> participants,
            Instant serverTime) {}

    /** Everything a member needs to render a room; WebSocket events keep it current afterwards. */
    public record RoomDetail(
            UUID id, String name, String inviteCode, UUID ownerId, String timezone, List<MemberView> members,
            TimerView timer, Leaderboard leaderboard, Instant serverTime) {}
}
