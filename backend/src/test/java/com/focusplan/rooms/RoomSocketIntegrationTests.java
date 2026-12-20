package com.focusplan.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.focus.FocusDtos.SessionResponse;
import com.focusplan.rooms.RoomDtos.RoomDetail;
import com.focusplan.support.StompTestClient;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class RoomSocketIntegrationTests extends RoomsTestSupport {

    @Autowired StringRedisTemplate redis;

    @Test
    void connectingNeedsAValidToken() throws Exception {
        BlockingQueue<String> errors = new LinkedBlockingQueue<>();
        try {
            StompTestClient.connect(port, null, errors).close();
        } catch (Exception expected) {
            // The server answers CONNECT with ERROR and closes the connection.
        }
        assertThat(errors.poll(5, TimeUnit.SECONDS)).isNotNull();

        BlockingQueue<String> badToken = new LinkedBlockingQueue<>();
        try {
            StompTestClient.connect(port, "Bearer not-a-jwt", badToken).close();
        } catch (Exception expected) {
            // as above
        }
        assertThat(badToken.poll(5, TimeUnit.SECONDS)).isNotNull();
    }

    @Test
    void onlyMembersMaySubscribeToARoom() throws Exception {
        TestUser ada = newUser();
        TestUser eve = newUser();
        RoomDetail room = createRoom(ada, "Members only");
        try (StompTestClient client = StompTestClient.connect(port, eve.bearer(), new LinkedBlockingQueue<>())) {
            client.subscribe(RoomBroadcaster.topic(room.id()));
            assertThat(client.awaitError()).contains("rooms you're in");
        }
    }

    @Test
    void focusSessionsShowAsPresenceAndOnlineStatusFollowsConnections() throws Exception {
        TestUser ada = newUser();
        TestUser bob = newUser();
        RoomDetail room = createRoom(ada, "Live");
        join(bob, room.inviteCode());
        String task = post(bob, "/api/v1/tasks", Map.of("title", "Read chapter 3", "plannedDate", "2027-03-01"))
                .expectStatus().isCreated().expectBody(Map.class).returnResult().getResponseBody().get("id").toString();

        try (StompTestClient adas = listen(ada, room.id())) {
            StompTestClient bobs = listen(bob, room.id());
            Map<String, Object> online = adas.await(m -> "online".equals(m.get("type"))
                    && bob.id().toString().equals(m.get("userId")), java.time.Duration.ofSeconds(5));
            assertThat(online.get("online")).isEqualTo(true);
            assertThat(room(ada, room.id()).members()).filteredOn(m -> m.userId().equals(bob.id()))
                    .singleElement().satisfies(m -> assertThat(m.online()).isTrue());

            SessionResponse session = post(bob, "/api/v1/focus/sessions", Map.of("taskId", task, "plannedMinutes", 50))
                    .expectStatus().isCreated().expectBody(SessionResponse.class).returnResult().getResponseBody();
            Map<String, Object> focusing = adas.await("presence");
            assertThat(focusing.get("userId")).isEqualTo(bob.id().toString());
            @SuppressWarnings("unchecked")
            Map<String, Object> presence = (Map<String, Object>) focusing.get("presence");
            assertThat(presence).containsEntry("status", "FOCUSING").containsEntry("taskTitle", "Read chapter 3")
                    .containsEntry("plannedMinutes", 50);
            assertThat(((Number) presence.get("remainingSeconds")).intValue()).isBetween(2990, 3000);

            // Stored in Redis with an expiry around the planned end.
            Long ttl = redis.getExpire(PresenceService.key(bob.id()), TimeUnit.SECONDS);
            assertThat(ttl).isBetween(50 * 60L, 55 * 60L + 5);
            assertThat(room(ada, room.id()).members()).filteredOn(m -> m.userId().equals(bob.id()))
                    .singleElement().satisfies(m -> assertThat(m.presence().taskTitle()).isEqualTo("Read chapter 3"));

            post(bob, "/api/v1/focus/sessions/" + session.id() + "/pause", null).expectStatus().isOk();
            assertThat(adas.await("presence").get("presence")).asInstanceOf(
                    org.assertj.core.api.InstanceOfAssertFactories.MAP).containsEntry("status", "PAUSED");

            post(bob, "/api/v1/focus/sessions/" + session.id() + "/end", null).expectStatus().isOk();
            Map<String, Object> stopped = adas.await("presence");
            assertThat(stopped.get("presence")).isNull();
            assertThat(redis.hasKey(PresenceService.key(bob.id()))).isFalse();

            bobs.close();
            Map<String, Object> offline = adas.await(m -> "online".equals(m.get("type"))
                    && bob.id().toString().equals(m.get("userId")), java.time.Duration.ofSeconds(5));
            assertThat(offline.get("online")).isEqualTo(false);
        }
    }

    @Test
    void joiningAndLeavingIsAnnounced() throws Exception {
        TestUser ada = newUser();
        TestUser bob = newUser();
        RoomDetail room = createRoom(ada, "Announcements");
        try (StompTestClient adas = listen(ada, room.id())) {
            join(bob, room.inviteCode());
            adas.await("members");
            Map<String, Object> board = adas.await("leaderboard");
            assertThat(board.toString()).contains(bob.id().toString());
            post(bob, "/api/v1/rooms/" + room.id() + "/leave", null).expectStatus().isNoContent();
            adas.await("members");
        }
    }
}
