package com.focusplan.rooms;

import com.focusplan.rooms.RoomDtos.RoomDetail;
import com.focusplan.support.IntegrationTest;
import com.focusplan.support.StompTestClient;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.support.MessageBuilder;

abstract class RoomsTestSupport extends IntegrationTest {

    @LocalServerPort int port;
    @Autowired SimpleBrokerMessageHandler broker;

    RoomDetail createRoom(TestUser owner, String name) {
        return post(owner, "/api/v1/rooms", Map.of("name", name)).expectStatus().isCreated()
                .expectBody(RoomDetail.class).returnResult().getResponseBody();
    }

    RoomDetail join(TestUser user, String inviteCode) {
        return post(user, "/api/v1/rooms/join", Map.of("inviteCode", inviteCode)).expectStatus().isOk()
                .expectBody(RoomDetail.class).returnResult().getResponseBody();
    }

    RoomDetail room(TestUser user, UUID roomId) {
        return get(user, "/api/v1/rooms/" + roomId).expectStatus().isOk()
                .expectBody(RoomDetail.class).returnResult().getResponseBody();
    }

    /** Connects as {@code user}, subscribes to the room and waits until the broker has registered it. */
    StompTestClient listen(TestUser user, UUID roomId) throws Exception {
        StompTestClient client = StompTestClient.connect(port, user.bearer(), new java.util.concurrent.LinkedBlockingQueue<>());
        int before = subscriptionsTo(roomId);
        client.subscribe(RoomBroadcaster.topic(roomId));
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (subscriptionsTo(roomId) <= before) {
            if (System.nanoTime() > deadline) throw new AssertionError("Subscription was not registered");
            Thread.sleep(20);
        }
        return client;
    }

    private int subscriptionsTo(UUID roomId) {
        SimpMessageHeaderAccessor h = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        h.setDestination(RoomBroadcaster.topic(roomId));
        Message<byte[]> probe = MessageBuilder.createMessage(new byte[0], h.getMessageHeaders());
        return broker.getSubscriptionRegistry().findSubscriptions(probe).values().stream().mapToInt(java.util.List::size).sum();
    }
}
