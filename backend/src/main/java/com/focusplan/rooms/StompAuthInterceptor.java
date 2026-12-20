package com.focusplan.rooms;

import java.security.Principal;
import java.util.UUID;
import java.util.regex.Matcher;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

/**
 * Authenticates STOMP clients. CONNECT must carry {@code Authorization: Bearer <access token>}; the
 * connection's user is then the token's subject (the user id). Subscriptions are limited to
 * {@code /topic/rooms/{id}} of rooms the user belongs to. Anything else gets a STOMP ERROR frame.
 * The HTTP handshake itself is public: browsers can't send headers on it.
 */
@Component
public class StompAuthInterceptor implements ChannelInterceptor {

    /** The authenticated user of a STOMP connection; {@link #getName()} is the user id. */
    public record StompUser(UUID id) implements Principal {
        @Override
        public String getName() {
            return id.toString();
        }
    }

    private final JwtDecoder jwtDecoder;
    private final RoomAccess access;

    public StompAuthInterceptor(JwtDecoder jwtDecoder, RoomAccess access) {
        this.jwtDecoder = jwtDecoder;
        this.access = access;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor stomp = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (stomp == null || stomp.getCommand() == null) return message;
        StompCommand command = stomp.getCommand();
        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            stomp.setUser(authenticate(stomp.getFirstNativeHeader("Authorization")));
        } else if (command == StompCommand.SUBSCRIBE) {
            UUID userId = userOf(stomp);
            Matcher m = stomp.getDestination() == null ? null : OnlineTracker.ROOM_TOPIC.matcher(stomp.getDestination());
            if (m == null || !m.matches() || !access.isMember(userId, UUID.fromString(m.group(1)))) {
                throw new MessageDeliveryException("You can only subscribe to rooms you're in");
            }
        } else if (command == StompCommand.SEND) {
            userOf(stomp);
        }
        return message;
    }

    private StompUser authenticate(String header) {
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new MessageDeliveryException("Missing access token");
        }
        try {
            Jwt jwt = jwtDecoder.decode(header.substring(7).strip());
            return new StompUser(UUID.fromString(jwt.getSubject()));
        } catch (JwtException | IllegalArgumentException e) {
            throw new MessageDeliveryException("Invalid or expired access token");
        }
    }

    private static UUID userOf(StompHeaderAccessor stomp) {
        if (stomp.getUser() == null) throw new MessageDeliveryException("Not authenticated");
        return UUID.fromString(stomp.getUser().getName());
    }
}
