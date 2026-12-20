package com.focusplan.rooms;

import java.security.Principal;
import java.util.UUID;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;

/** Client → server STOMP messages. */
@Controller
public class RoomSocketController {

    private final OnlineTracker online;
    private final RoomAccess access;

    public RoomSocketController(OnlineTracker online, RoomAccess access) {
        this.online = online;
        this.access = access;
    }

    /** Keeps the sender "online" in the room for another {@link OnlineTracker#TTL}. */
    @MessageMapping("/rooms/{roomId}/ping")
    public void ping(@DestinationVariable UUID roomId, Principal user, SimpMessageHeaderAccessor headers) {
        UUID userId = UUID.fromString(user.getName());
        if (headers.getSessionId() != null && access.isMember(userId, roomId)) {
            online.ping(headers.getSessionId(), roomId, userId);
        }
    }
}
