package com.focusplan.rooms;

import com.focusplan.common.security.CurrentUserId;
import com.focusplan.rooms.RoomDtos.CreateRoomRequest;
import com.focusplan.rooms.RoomDtos.JoinRoomRequest;
import com.focusplan.rooms.RoomDtos.Leaderboard;
import com.focusplan.rooms.RoomDtos.MemberView;
import com.focusplan.rooms.RoomDtos.RoomDetail;
import com.focusplan.rooms.RoomDtos.RoomSummary;
import com.focusplan.rooms.RoomDtos.StartTimerRequest;
import com.focusplan.rooms.RoomDtos.TimerView;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Study rooms. Live updates arrive over STOMP: connect to {@code /ws} with an
 * {@code Authorization: Bearer <access token>} header, subscribe to {@code /topic/rooms/{id}}, and send
 * to {@code /app/rooms/{id}/ping} every ~30 s to stay "online".
 */
@RestController
@RequestMapping("/api/v1/rooms")
public class RoomController {

    private final RoomService rooms;
    private final RoomAccess access;
    private final RoomTimerService timers;
    private final LeaderboardService leaderboards;

    public RoomController(RoomService rooms, RoomAccess access, RoomTimerService timers,
            LeaderboardService leaderboards) {
        this.rooms = rooms;
        this.access = access;
        this.timers = timers;
        this.leaderboards = leaderboards;
    }

    @GetMapping
    public List<RoomSummary> list(@CurrentUserId UUID userId) {
        return rooms.list(userId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RoomDetail create(@CurrentUserId UUID userId, @Valid @RequestBody CreateRoomRequest request) {
        return rooms.create(userId, request.name());
    }

    @PostMapping("/join")
    public RoomDetail join(@CurrentUserId UUID userId, @Valid @RequestBody JoinRoomRequest request) {
        return rooms.join(userId, request.inviteCode());
    }

    @GetMapping("/{roomId}")
    public RoomDetail get(@CurrentUserId UUID userId, @PathVariable UUID roomId) {
        return rooms.get(userId, roomId);
    }

    @GetMapping("/{roomId}/members")
    public List<MemberView> members(@CurrentUserId UUID userId, @PathVariable UUID roomId) {
        return rooms.members(userId, roomId);
    }

    @PostMapping("/{roomId}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@CurrentUserId UUID userId, @PathVariable UUID roomId) {
        rooms.leave(userId, roomId);
    }

    /** {@code week} is any date in the wanted week (default: this week, in the room's time zone). */
    @GetMapping("/{roomId}/leaderboard")
    public Leaderboard leaderboard(@CurrentUserId UUID userId, @PathVariable UUID roomId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate week) {
        ZoneId zone = access.requireMember(userId, roomId).zone();
        LocalDate start = week == null ? leaderboards.currentWeek(zone)
                : week.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
        return leaderboards.get(roomId, zone, start);
    }

    @PostMapping("/{roomId}/timer")
    @ResponseStatus(HttpStatus.CREATED)
    public TimerView startTimer(@CurrentUserId UUID userId, @PathVariable UUID roomId,
            @Valid @RequestBody StartTimerRequest request) {
        return timers.start(userId, roomId, request);
    }

    @DeleteMapping("/{roomId}/timer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stopTimer(@CurrentUserId UUID userId, @PathVariable UUID roomId) {
        timers.stop(userId, roomId);
    }

    @PostMapping("/{roomId}/timer/pause")
    public TimerView pauseTimer(@CurrentUserId UUID userId, @PathVariable UUID roomId) {
        return timers.pause(userId, roomId);
    }

    @PostMapping("/{roomId}/timer/resume")
    public TimerView resumeTimer(@CurrentUserId UUID userId, @PathVariable UUID roomId) {
        return timers.resume(userId, roomId);
    }

    @PostMapping("/{roomId}/timer/join")
    public TimerView joinTimer(@CurrentUserId UUID userId, @PathVariable UUID roomId) {
        return timers.join(userId, roomId);
    }

    @PostMapping("/{roomId}/timer/leave")
    public TimerView leaveTimer(@CurrentUserId UUID userId, @PathVariable UUID roomId) {
        return timers.leave(userId, roomId);
    }
}
