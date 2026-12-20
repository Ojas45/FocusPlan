package com.focusplan.rooms;

import java.security.Principal;
import java.time.Duration;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;
import org.springframework.web.socket.messaging.SessionUnsubscribeEvent;

/**
 * "Online" = has the room open. A member is online in a room while at least one of their WebSocket
 * connections subscribes to it (several tabs count once). Redis holds, per room and user, the set of
 * connection ids, with a TTL the client refreshes by pinging; a crashed server therefore can't leave
 * anyone online for more than {@link #TTL}.
 */
@Component
public class OnlineTracker {

    private static final Logger log = LoggerFactory.getLogger(OnlineTracker.class);
    static final Duration TTL = Duration.ofSeconds(75);
    static final Pattern ROOM_TOPIC = Pattern.compile("^/topic/rooms/([0-9a-fA-F-]{36})$");

    private record Subscription(UUID roomId, UUID userId) {}

    private final StringRedisTemplate redis;
    private final RoomBroadcaster broadcaster;
    /** connection id → subscription id → room subscription, for unsubscribe and disconnect. */
    private final Map<String, Map<String, Subscription>> connections = new ConcurrentHashMap<>();

    public OnlineTracker(StringRedisTemplate redis, RoomBroadcaster broadcaster) {
        this.redis = redis;
        this.broadcaster = broadcaster;
    }

    static String key(UUID roomId, UUID userId) {
        return "online:" + roomId + ":" + userId;
    }

    @EventListener
    public void onSubscribe(SessionSubscribeEvent event) {
        StompHeaderAccessor h = StompHeaderAccessor.wrap(event.getMessage());
        Principal user = event.getUser();
        Matcher m = h.getDestination() == null ? null : ROOM_TOPIC.matcher(h.getDestination());
        if (user == null || m == null || !m.matches() || h.getSessionId() == null) return;
        Subscription sub = new Subscription(UUID.fromString(m.group(1)), UUID.fromString(user.getName()));
        connections.computeIfAbsent(h.getSessionId(), k -> new ConcurrentHashMap<>())
                .put(String.valueOf(h.getSubscriptionId()), sub);
        boolean wasOnline = isOnline(sub.roomId(), sub.userId());
        try {
            String key = key(sub.roomId(), sub.userId());
            redis.opsForSet().add(key, h.getSessionId());
            redis.expire(key, TTL);
        } catch (RuntimeException e) {
            log.warn("Could not record online status", e);
            return;
        }
        if (!wasOnline) {
            broadcaster.send(sub.roomId(), "online", "userId", sub.userId(), "online", true);
        }
    }

    @EventListener
    public void onUnsubscribe(SessionUnsubscribeEvent event) {
        StompHeaderAccessor h = StompHeaderAccessor.wrap(event.getMessage());
        Map<String, Subscription> subs = h.getSessionId() == null ? null : connections.get(h.getSessionId());
        Subscription sub = subs == null ? null : subs.remove(String.valueOf(h.getSubscriptionId()));
        if (sub != null) {
            leave(h.getSessionId(), List.of(sub));
        }
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        Map<String, Subscription> subs = connections.remove(event.getSessionId());
        if (subs != null) {
            leave(event.getSessionId(), subs.values());
        }
    }

    /** Keeps a connection's rooms marked online; clients call this every ~30 seconds. */
    public void ping(String connectionId, UUID roomId, UUID userId) {
        try {
            String key = key(roomId, userId);
            redis.opsForSet().add(key, connectionId);
            redis.expire(key, TTL);
        } catch (RuntimeException e) {
            log.warn("Could not refresh online status", e);
        }
    }

    /** Called when a member leaves the room for good. */
    public void forget(UUID roomId, UUID userId) {
        try {
            redis.delete(key(roomId, userId));
        } catch (RuntimeException e) {
            log.warn("Could not clear online status", e);
        }
    }

    public boolean isOnline(UUID roomId, UUID userId) {
        try {
            Long n = redis.opsForSet().size(key(roomId, userId));
            return n != null && n > 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public Set<UUID> onlineAmong(UUID roomId, Collection<UUID> userIds) {
        Set<UUID> online = new HashSet<>();
        for (UUID id : userIds) {
            if (isOnline(roomId, id)) online.add(id);
        }
        return online;
    }

    private void leave(String connectionId, Collection<Subscription> subs) {
        for (Subscription sub : subs) {
            try {
                redis.opsForSet().remove(key(sub.roomId(), sub.userId()), connectionId);
            } catch (RuntimeException e) {
                log.warn("Could not clear online status", e);
                continue;
            }
            if (!isOnline(sub.roomId(), sub.userId())) {
                broadcaster.send(sub.roomId(), "online", "userId", sub.userId(), "online", false);
            }
        }
    }
}
