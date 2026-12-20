package com.focusplan.rooms;

import com.focusplan.common.error.ForbiddenException;
import com.focusplan.common.error.ResourceNotFoundException;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Membership checks. Non-members get 404 ("Room not found"), so a room's existence never leaks. */
@Component
public class RoomAccess {

    static final String NOT_FOUND = "Room not found";

    private final RoomRepository rooms;
    private final RoomMembers members;

    public RoomAccess(RoomRepository rooms, RoomMembers members) {
        this.rooms = rooms;
        this.members = members;
    }

    public Room requireMember(UUID userId, UUID roomId) {
        Room room = rooms.findById(roomId).orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND));
        if (!members.isMember(roomId, userId)) {
            throw new ResourceNotFoundException(NOT_FOUND);
        }
        return room;
    }

    public Room requireOwner(UUID userId, UUID roomId) {
        Room room = requireMember(userId, roomId);
        if (!room.isOwnedBy(userId)) {
            throw new ForbiddenException("Only the room's owner can do that");
        }
        return room;
    }

    public boolean isMember(UUID userId, UUID roomId) {
        return members.isMember(roomId, userId);
    }
}
