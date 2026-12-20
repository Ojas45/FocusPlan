package com.focusplan.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.rooms.RoomDtos.MemberView;
import com.focusplan.rooms.RoomDtos.RoomDetail;
import com.focusplan.rooms.RoomDtos.RoomSummary;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;

class RoomsIntegrationTests extends RoomsTestSupport {

    @Test
    void createJoinListAndLeave() {
        TestUser ada = newUser("Asia/Kolkata");
        TestUser bob = newUser();

        RoomDetail created = createRoom(ada, "  Exam prep  ");
        assertThat(created.name()).isEqualTo("Exam prep");
        assertThat(created.inviteCode()).hasSize(8).matches("[" + InviteCodes.ALPHABET + "]+");
        assertThat(created.ownerId()).isEqualTo(ada.id());
        assertThat(created.timezone()).isEqualTo("Asia/Kolkata");
        assertThat(created.members()).extracting(MemberView::userId).containsExactly(ada.id());

        // Codes are forgiving about case, spaces and dashes; joining twice is harmless.
        String sloppy = created.inviteCode().substring(0, 4).toLowerCase() + "-" + created.inviteCode().substring(4);
        RoomDetail joined = join(bob, sloppy);
        assertThat(joined.id()).isEqualTo(created.id());
        assertThat(join(bob, created.inviteCode()).members()).hasSize(2);

        RoomDetail seen = room(bob, created.id());
        assertThat(seen.members()).extracting(MemberView::userId).containsExactly(ada.id(), bob.id());
        assertThat(seen.members().get(0).owner()).isTrue();
        // Room-mates see a name, never the email.
        assertThat(seen.members().get(0).name()).isEqualTo(RoomMembers.displayName(ada.email()))
                .doesNotContain("@").isNotBlank();
        assertThat(seen.leaderboard().entries()).hasSize(2);

        List<RoomSummary> bobsRooms = get(bob, "/api/v1/rooms").expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<RoomSummary>>() {}).returnResult().getResponseBody();
        assertThat(bobsRooms).singleElement().satisfies(r -> {
            assertThat(r.memberCount()).isEqualTo(2);
            assertThat(r.owner()).isFalse();
        });

        post(bob, "/api/v1/rooms/" + created.id() + "/leave", null).expectStatus().isNoContent();
        get(bob, "/api/v1/rooms/" + created.id()).expectStatus().isNotFound();
        assertThat(room(ada, created.id()).members()).hasSize(1);
    }

    @Test
    void outsidersCannotSeeARoom() {
        TestUser ada = newUser();
        TestUser eve = newUser();
        RoomDetail room = createRoom(ada, "Private");
        get(eve, "/api/v1/rooms/" + room.id()).expectStatus().isNotFound()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);
        get(eve, "/api/v1/rooms/" + room.id() + "/members").expectStatus().isNotFound();
        get(eve, "/api/v1/rooms/" + room.id() + "/leaderboard").expectStatus().isNotFound();
        post(eve, "/api/v1/rooms/" + room.id() + "/leave", null).expectStatus().isNotFound();
        post(eve, "/api/v1/rooms/join", Map.of("inviteCode", "ZZZZZZZZ")).expectStatus().isNotFound()
                .expectBody().jsonPath("$.detail").isEqualTo("No room has that invite code");
        rest.get().uri("/api/v1/rooms").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void ownershipPassesToTheLongestStandingMemberAndTheLastOneOutDeletesTheRoom() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        TestUser cy = newUser();
        RoomDetail room = createRoom(ada, "Hand-over");
        join(bob, room.inviteCode());
        join(cy, room.inviteCode());

        post(ada, "/api/v1/rooms/" + room.id() + "/leave", null).expectStatus().isNoContent();
        assertThat(room(cy, room.id()).ownerId()).isEqualTo(bob.id());

        post(bob, "/api/v1/rooms/" + room.id() + "/leave", null).expectStatus().isNoContent();
        post(cy, "/api/v1/rooms/" + room.id() + "/leave", null).expectStatus().isNoContent();
        // Gone: its code no longer works.
        post(ada, "/api/v1/rooms/join", Map.of("inviteCode", room.inviteCode())).expectStatus().isNotFound();
    }

    @Test
    void deletingAnAccountHandsTheRoomOn() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        RoomDetail room = createRoom(ada, "Owner leaves");
        join(bob, room.inviteCode());

        rest.method(org.springframework.http.HttpMethod.DELETE).uri("/api/v1/users/me")
                .header("Authorization", ada.bearer()).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("password", "correct horse battery")).exchange().expectStatus().isNoContent();

        RoomDetail after = room(bob, room.id());
        assertThat(after.ownerId()).isEqualTo(bob.id());
        assertThat(after.members()).extracting(MemberView::userId).containsExactly(bob.id());
    }

    @Test
    void validatesNames() {
        TestUser ada = newUser();
        post(ada, "/api/v1/rooms", Map.of("name", " ")).expectStatus().isBadRequest();
        post(ada, "/api/v1/rooms", Map.of("name", "x".repeat(81))).expectStatus().isBadRequest();
    }

    @Test
    void aUserCanBeInAtMostTenRooms() {
        TestUser ada = newUser();
        for (int i = 0; i < RoomService.MAX_ROOMS_PER_USER; i++) createRoom(ada, "Room " + i);
        post(ada, "/api/v1/rooms", Map.of("name", "One too many")).expectStatus().isEqualTo(409);
    }
}
