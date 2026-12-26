package com.focusplan.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.focus.FocusSessionRepository;
import com.focusplan.focus.FocusStatus;
import com.focusplan.rooms.RoomDtos.RoomDetail;
import com.focusplan.rooms.RoomDtos.TimerView;
import com.focusplan.support.StompTestClient;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The group timer, driven by calling {@link RoomTimerService#advanceIfDue} with the phase's end time
 * instead of waiting for the scheduler. Phases here are long enough that the real scheduler never fires.
 */
class RoomTimerIntegrationTests extends RoomsTestSupport {

    @Autowired RoomTimerService timers;
    @Autowired FocusSessionRepository sessions;

    private TimerView start(TestUser owner, UUID roomId, int focus, int rest, int rounds) {
        return post(owner, "/api/v1/rooms/" + roomId + "/timer",
                Map.of("focusMinutes", focus, "breakMinutes", rest, "rounds", rounds))
                .expectStatus().isCreated().expectBody(TimerView.class).returnResult().getResponseBody();
    }

    private FocusStatus activeStatusOf(TestUser user) {
        return sessions.findAll().stream().filter(s -> s.getUserId().equals(user.id()))
                .filter(s -> s.getStatus() == FocusStatus.RUNNING || s.getStatus() == FocusStatus.PAUSED)
                .map(s -> s.getStatus()).findFirst().orElse(null);
    }

    private long completedSessionsOf(TestUser user) {
        return sessions.findAll().stream()
                .filter(s -> s.getUserId().equals(user.id()) && s.getStatus() == FocusStatus.COMPLETED).count();
    }

    @Test
    void runsFocusAndBreakRoundsForEveryoneWhoJoined() throws Exception {
        TestUser ada = newUser();
        TestUser bob = newUser();
        TestUser cy = newUser();
        RoomDetail room = createRoom(ada, "Pomodoro");
        join(bob, room.inviteCode());
        join(cy, room.inviteCode());

        try (StompTestClient cys = listen(cy, room.id())) {
            TimerView started = start(ada, room.id(), 25, 5, 2);
            assertThat(started.phase()).isEqualTo("FOCUS");
            assertThat(started.round()).isEqualTo(1);
            assertThat(started.remainingSeconds()).isBetween(1499, 1500);
            assertThat(started.participants()).containsExactly(ada.id());
            assertThat(cys.await("timer")).containsEntry("event", "focus-started");
            // The owner takes part: the timer started a focus session for them.
            assertThat(activeStatusOf(ada)).isEqualTo(FocusStatus.RUNNING);

            TimerView joined = post(bob, "/api/v1/rooms/" + room.id() + "/timer/join", null).expectStatus().isOk()
                    .expectBody(TimerView.class).returnResult().getResponseBody();
            assertThat(joined.participants()).containsExactlyInAnyOrder(ada.id(), bob.id());
            assertThat(activeStatusOf(bob)).isEqualTo(FocusStatus.RUNNING);
            assertThat(activeStatusOf(cy)).isNull();
            assertThat(cys.await("timer")).containsEntry("event", "updated");

            // Focus ends → break: everyone's sessions complete.
            timers.advanceIfDue(room.id(), started.phaseEndsAt());
            Map<String, Object> rest = cys.await(m -> "timer".equals(m.get("type")) && "break-started".equals(m.get("event")),
                    java.time.Duration.ofSeconds(5));
            assertThat(rest.get("timer").toString()).contains("BREAK");
            assertThat(activeStatusOf(ada)).isNull();
            assertThat(completedSessionsOf(ada)).isEqualTo(1);
            assertThat(completedSessionsOf(bob)).isEqualTo(1);

            // Break ends → round 2 focus: new sessions for the participants.
            TimerView onBreak = room(ada, room.id()).timer();
            assertThat(onBreak.phase()).isEqualTo("BREAK");
            timers.advanceIfDue(room.id(), onBreak.phaseEndsAt());
            cys.await(m -> "timer".equals(m.get("type")) && "focus-started".equals(m.get("event")), java.time.Duration.ofSeconds(5));
            TimerView round2 = room(bob, room.id()).timer();
            assertThat(round2.round()).isEqualTo(2);
            assertThat(activeStatusOf(bob)).isEqualTo(FocusStatus.RUNNING);

            // Last focus ends → finished, no break after it.
            timers.advanceIfDue(room.id(), round2.phaseEndsAt());
            cys.await(m -> "timer".equals(m.get("type")) && "finished".equals(m.get("event")), java.time.Duration.ofSeconds(5));
            assertThat(room(ada, room.id()).timer()).isNull();
            assertThat(completedSessionsOf(bob)).isEqualTo(2);
            assertThat(activeStatusOf(bob)).isNull();
        }
    }

    @Test
    void onlyTheOwnerStartsAndStopsTheTimer() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        RoomDetail room = createRoom(ada, "Owner controls");
        join(bob, room.inviteCode());

        post(bob, "/api/v1/rooms/" + room.id() + "/timer", Map.of("focusMinutes", 25, "breakMinutes", 5, "rounds", 4))
                .expectStatus().isForbidden().expectBody().jsonPath("$.detail").isEqualTo("Only the room's owner can do that");
        start(ada, room.id(), 25, 5, 4);
        post(ada, "/api/v1/rooms/" + room.id() + "/timer", Map.of("focusMinutes", 25, "breakMinutes", 5, "rounds", 4))
                .expectStatus().isEqualTo(409);
        delete(bob, "/api/v1/rooms/" + room.id() + "/timer").expectStatus().isForbidden();

        delete(ada, "/api/v1/rooms/" + room.id() + "/timer").expectStatus().isNoContent();
        assertThat(room(bob, room.id()).timer()).isNull();
        assertThat(activeStatusOf(ada)).isNull();
        delete(ada, "/api/v1/rooms/" + room.id() + "/timer").expectStatus().isNotFound();
        post(ada, "/api/v1/rooms/" + room.id() + "/timer", Map.of("focusMinutes", 0, "breakMinutes", 5, "rounds", 4))
                .expectStatus().isBadRequest();
    }

    @Test
    void joiningWhileFocusingAloneIsRefusedAndLeavingEndsYourSession() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        RoomDetail room = createRoom(ada, "Busy");
        join(bob, room.inviteCode());
        String solo = post(bob, "/api/v1/focus/sessions", Map.of("plannedMinutes", 25)).expectStatus().isCreated()
                .expectBody(Map.class).returnResult().getResponseBody().get("id").toString();
        start(ada, room.id(), 25, 5, 1);

        post(bob, "/api/v1/rooms/" + room.id() + "/timer/join", null).expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.detail").isEqualTo("End your own focus session before joining the room's timer");
        post(bob, "/api/v1/focus/sessions/" + solo + "/end", null).expectStatus().isOk();
        post(bob, "/api/v1/rooms/" + room.id() + "/timer/join", null).expectStatus().isOk();
        assertThat(activeStatusOf(bob)).isEqualTo(FocusStatus.RUNNING);

        TimerView after = post(bob, "/api/v1/rooms/" + room.id() + "/timer/leave", null).expectStatus().isOk()
                .expectBody(TimerView.class).returnResult().getResponseBody();
        assertThat(after.participants()).containsExactly(ada.id());
        assertThat(activeStatusOf(bob)).isNull();
    }

    @Test
    void catchesUpOverSeveralMissedPhases() {
        TestUser ada = newUser();
        RoomDetail room = createRoom(ada, "Downtime");
        TimerView started = start(ada, room.id(), 25, 5, 3);
        // 25 + 5 + 25 + 1 minutes later: round 2 is over and round 2's break is under way.
        Instant later = started.phaseStartedAt().plusSeconds((25 + 5 + 25 + 1) * 60);
        timers.advanceIfDue(room.id(), later);
        TimerView now = room(ada, room.id()).timer();
        assertThat(now.phase()).isEqualTo("BREAK");
        assertThat(now.round()).isEqualTo(2);
        assertThat(now.phaseEndsAt()).isEqualTo(started.phaseStartedAt().plusSeconds((25 + 5 + 25 + 5) * 60));
        assertThat(activeStatusOf(ada)).isNull();
    }

    private TimerView timerAction(TestUser user, UUID roomId, String action) {
        return post(user, "/api/v1/rooms/" + roomId + "/timer/" + action, null).expectStatus().isOk()
                .expectBody(TimerView.class).returnResult().getResponseBody();
    }

    @Test
    void theOwnerPausesAndResumesTheTimerForEveryone() throws Exception {
        TestUser ada = newUser();
        TestUser bob = newUser();
        TestUser cy = newUser();
        RoomDetail room = createRoom(ada, "Pausable");
        join(bob, room.inviteCode());
        join(cy, room.inviteCode());
        TimerView started = start(ada, room.id(), 25, 5, 2);
        timerAction(bob, room.id(), "join");

        try (StompTestClient cys = listen(cy, room.id())) {
            post(bob, "/api/v1/rooms/" + room.id() + "/timer/pause", null).expectStatus().isForbidden();

            TimerView paused = timerAction(ada, room.id(), "pause");
            assertThat(paused.paused()).isTrue();
            assertThat(cys.await("timer")).containsEntry("event", "paused");
            assertThat(activeStatusOf(ada)).isEqualTo(FocusStatus.PAUSED);
            assertThat(activeStatusOf(bob)).isEqualTo(FocusStatus.PAUSED);
            post(ada, "/api/v1/rooms/" + room.id() + "/timer/pause", null).expectStatus().isEqualTo(409);

            // Frozen: time passing doesn't count down, and the phase doesn't end at its old time.
            Thread.sleep(1_100);
            assertThat(room(cy, room.id()).timer().remainingSeconds()).isEqualTo(paused.remainingSeconds());
            timers.advanceIfDue(room.id(), started.phaseEndsAt().plusSeconds(60));
            assertThat(room(cy, room.id()).timer().phase()).isEqualTo("FOCUS");

            // Joining while paused: their session starts on resume.
            timerAction(cy, room.id(), "join");
            assertThat(activeStatusOf(cy)).isNull();

            TimerView resumed = timerAction(ada, room.id(), "resume");
            assertThat(resumed.paused()).isFalse();
            assertThat(cys.await(m -> "timer".equals(m.get("type")) && "resumed".equals(m.get("event")),
                    java.time.Duration.ofSeconds(5))).isNotNull();
            assertThat(resumed.phaseEndsAt()).isAfter(started.phaseEndsAt().plusMillis(1_000));
            assertThat(resumed.remainingSeconds()).isBetween(paused.remainingSeconds() - 1, paused.remainingSeconds());
            assertThat(activeStatusOf(ada)).isEqualTo(FocusStatus.RUNNING);
            assertThat(activeStatusOf(bob)).isEqualTo(FocusStatus.RUNNING);
            assertThat(activeStatusOf(cy)).isEqualTo(FocusStatus.RUNNING);
            post(ada, "/api/v1/rooms/" + room.id() + "/timer/resume", null).expectStatus().isEqualTo(409);

            // The moved end is what counts now.
            timers.advanceIfDue(room.id(), started.phaseEndsAt());
            assertThat(room(cy, room.id()).timer().phase()).isEqualTo("FOCUS");
            timers.advanceIfDue(room.id(), resumed.phaseEndsAt());
            assertThat(room(cy, room.id()).timer().phase()).isEqualTo("BREAK");
        }
        // Paused time isn't focus time: about a second short of the full 25 minutes.
        int focused = sessions.findAll().stream().filter(s -> s.getUserId().equals(bob.id())
                && s.getStatus() == FocusStatus.COMPLETED).findFirst().orElseThrow().focusedSecondsAt(Instant.now());
        assertThat(focused).isLessThan(25 * 60);
    }

    @Test
    void aTimerLeftPausedTooLongIsStopped() {
        TestUser ada = newUser();
        RoomDetail room = createRoom(ada, "Forgotten");
        start(ada, room.id(), 25, 5, 2);
        TimerView paused = timerAction(ada, room.id(), "pause");
        Instant pausedAt = paused.serverTime();

        timers.advanceIfDue(room.id(), pausedAt.plus(RoomTimerService.MAX_PAUSE).minusSeconds(60));
        assertThat(room(ada, room.id()).timer()).isNotNull();
        timers.advanceIfDue(room.id(), pausedAt.plus(RoomTimerService.MAX_PAUSE));
        assertThat(room(ada, room.id()).timer()).isNull();
        assertThat(activeStatusOf(ada)).isNull();
        assertThat(completedSessionsOf(ada)).isEqualTo(1);
    }

    @Test
    void theSweepLeavesARunningTimerAloneAndADeletedRoomTakesItsTimerAlong() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        RoomDetail room = createRoom(ada, "Sweep");
        join(bob, room.inviteCode());
        TimerView started = start(ada, room.id(), 25, 5, 2);
        post(bob, "/api/v1/rooms/" + room.id() + "/timer/join", null).expectStatus().isOk();

        timers.rescheduleAll();
        timers.sweep();
        assertThat(timers.current(room.id()).phaseEndsAt()).isEqualTo(started.phaseEndsAt());

        timers.memberLeft(room.id(), bob.id());
        assertThat(activeStatusOf(bob)).isNull();
        assertThat(timers.current(room.id()).participants()).containsExactly(ada.id());

        timers.roomDeleted(room.id());
        assertThat(timers.current(room.id())).isNull();
        assertThat(activeStatusOf(ada)).isNull();
    }
}
