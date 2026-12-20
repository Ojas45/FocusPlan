package com.focusplan.rooms;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * Sends room events to {@code /topic/rooms/{roomId}}. Every message has a {@code type}:
 * <ul>
 *   <li>{@code presence} — {@code userId}, {@code presence} (null when they stopped focusing)</li>
 *   <li>{@code online} — {@code userId}, {@code online}</li>
 *   <li>{@code members} — someone joined or left, or the owner changed; refetch the room</li>
 *   <li>{@code timer} — {@code event} (focus-started, break-started, finished, stopped, updated), {@code timer}</li>
 *   <li>{@code leaderboard} — {@code leaderboard}</li>
 * </ul>
 * Broadcasting never throws: a failed send must not undo the change that caused it.
 */
@Component
public class RoomBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(RoomBroadcaster.class);

    private final SimpMessagingTemplate messaging;

    public RoomBroadcaster(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    public static String topic(UUID roomId) {
        return "/topic/rooms/" + roomId;
    }

    public void send(UUID roomId, String type, Object... keysAndValues) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", type);
        for (int i = 0; i + 1 < keysAndValues.length; i += 2) {
            payload.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        try {
            messaging.convertAndSend(topic(roomId), (Object) payload);
        } catch (RuntimeException e) {
            log.warn("Could not broadcast {} to room {}", type, roomId, e);
        }
    }
}
