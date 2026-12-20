package com.focusplan.rooms;

import com.focusplan.common.error.ConflictException;
import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.common.ratelimit.RateLimit;
import com.focusplan.common.ratelimit.RateLimiter;
import com.focusplan.common.tx.AfterCommit;
import com.focusplan.rooms.RoomDtos.MemberView;
import com.focusplan.rooms.RoomDtos.PresenceView;
import com.focusplan.rooms.RoomDtos.RoomDetail;
import com.focusplan.rooms.RoomDtos.RoomSummary;
import com.focusplan.user.AccountDeleting;
import com.focusplan.user.UserService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RoomService {

    static final int MAX_MEMBERS = 20;
    static final int MAX_ROOMS_PER_USER = 10;

    private final RoomRepository rooms;
    private final RoomMembers members;
    private final RoomAccess access;
    private final PresenceService presence;
    private final OnlineTracker online;
    private final LeaderboardService leaderboards;
    private final RoomTimerService timers;
    private final RoomBroadcaster broadcaster;
    private final UserService users;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    public RoomService(RoomRepository rooms, RoomMembers members, RoomAccess access, PresenceService presence,
            OnlineTracker online, LeaderboardService leaderboards, RoomTimerService timers,
            RoomBroadcaster broadcaster, UserService users, RateLimiter rateLimiter, Clock clock) {
        this.rooms = rooms;
        this.members = members;
        this.access = access;
        this.presence = presence;
        this.online = online;
        this.leaderboards = leaderboards;
        this.timers = timers;
        this.broadcaster = broadcaster;
        this.users = users;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<RoomSummary> list(UUID userId) {
        return members.roomsOf(userId).stream()
                .map(m -> new RoomSummary(m.roomId(), m.name(), m.ownerId().equals(userId), m.memberCount()))
                .toList();
    }

    @Transactional
    public RoomDetail create(UUID userId, String name) {
        requireRoomToSpare(userId);
        Instant now = clock.instant();
        // Flushed now: room_members is written with plain SQL right after and references this row.
        Room room = rooms.saveAndFlush(new Room(name.strip(), userId, uniqueInviteCode(), users.zoneOf(userId).getId(), now));
        members.add(room.getId(), userId, now);
        return detail(room, userId);
    }

    /** Joining a room you're already in just returns it. */
    @Transactional
    public RoomDetail join(UUID userId, String inviteCode) {
        rateLimiter.consume(RateLimit.JOIN_ROOM_PER_USER, userId.toString());
        Room room = rooms.findByInviteCode(InviteCodes.normalize(inviteCode))
                .orElseThrow(() -> new ResourceNotFoundException("No room has that invite code"));
        if (members.isMember(room.getId(), userId)) {
            return detail(room, userId);
        }
        if (members.count(room.getId()) >= MAX_MEMBERS) {
            throw new ConflictException("This room is full (" + MAX_MEMBERS + " people)");
        }
        requireRoomToSpare(userId);
        members.add(room.getId(), userId, clock.instant());
        ZoneId zone = room.zone();
        AfterCommit.run(() -> {
            leaderboards.memberJoined(room.getId(), zone, userId);
            broadcaster.send(room.getId(), "members");
            leaderboards.broadcast(room.getId(), zone);
        });
        return detail(room, userId);
    }

    @Transactional(readOnly = true)
    public RoomDetail get(UUID userId, UUID roomId) {
        return detail(access.requireMember(userId, roomId), userId);
    }

    @Transactional(readOnly = true)
    public List<MemberView> members(UUID userId, UUID roomId) {
        return memberViews(access.requireMember(userId, roomId));
    }

    /**
     * Leaves a room. If the owner leaves, the longest-standing member becomes owner; the last one out
     * deletes the room.
     */
    @Transactional
    public void leave(UUID userId, UUID roomId) {
        Room room = access.requireMember(userId, roomId);
        members.remove(roomId, userId);
        boolean deleted = false;
        if (room.isOwnedBy(userId)) {
            var next = members.longestStandingExcept(roomId, userId);
            if (next.isPresent()) {
                room.transferTo(next.get());
            } else {
                rooms.delete(room);
                deleted = true;
            }
        }
        boolean roomGone = deleted;
        ZoneId zone = room.zone();
        AfterCommit.run(() -> {
            online.forget(roomId, userId);
            if (roomGone) {
                timers.roomDeleted(roomId);
                return;
            }
            timers.memberLeft(roomId, userId);
            leaderboards.memberLeft(roomId, zone, userId);
            broadcaster.send(roomId, "members");
            leaderboards.broadcast(roomId, zone);
        });
    }

    /** Before an account is deleted, it leaves every room (passing ownership on). */
    @EventListener
    public void onAccountDeleting(AccountDeleting event) {
        for (RoomMembers.Membership m : members.roomsOf(event.userId())) {
            leave(event.userId(), m.roomId());
        }
    }

    private RoomDetail detail(Room room, UUID viewerId) {
        ZoneId zone = room.zone();
        return new RoomDetail(room.getId(), room.getName(), room.getInviteCode(), room.getOwnerId(), zone.getId(),
                memberViews(room), timers.current(room.getId()),
                leaderboards.get(room.getId(), zone, leaderboards.currentWeek(zone)), clock.instant());
    }

    private List<MemberView> memberViews(Room room) {
        List<RoomMembers.Member> roster = members.list(room.getId());
        List<UUID> ids = roster.stream().map(RoomMembers.Member::userId).toList();
        Map<UUID, PresenceView> now = presence.of(ids);
        Set<UUID> onlineIds = online.onlineAmong(room.getId(), ids);
        return roster.stream()
                .map(m -> new MemberView(m.userId(), m.name(), room.isOwnedBy(m.userId()), onlineIds.contains(m.userId()),
                        now.get(m.userId())))
                .toList();
    }

    private void requireRoomToSpare(UUID userId) {
        if (members.roomCountOf(userId) >= MAX_ROOMS_PER_USER) {
            throw new ConflictException("You can be in up to " + MAX_ROOMS_PER_USER + " rooms. Leave one first.");
        }
    }

    private String uniqueInviteCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            String code = InviteCodes.generate();
            if (!rooms.existsByInviteCode(code)) return code;
        }
        throw new IllegalStateException("Could not generate a unique invite code");
    }
}
