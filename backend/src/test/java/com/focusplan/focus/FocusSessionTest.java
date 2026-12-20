package com.focusplan.focus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.focusplan.common.error.ConflictException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FocusSessionTest {

    private static final Instant T0 = Instant.parse("2027-03-01T09:00:00Z");

    private static Instant at(int minutes) {
        return T0.plusSeconds(minutes * 60L);
    }

    private FocusSession started() {
        return new FocusSession(UUID.randomUUID(), null, 25, T0);
    }

    @Test
    void countsWallClockTimeWhileRunning() {
        assertThat(started().focusedSecondsAt(at(10))).isEqualTo(600);
    }

    @Test
    void roundsToTheNearestSecond() {
        // A room timer starts a session a few ms into its phase and ends it when the phase ends.
        FocusSession s = new FocusSession(UUID.randomUUID(), null, 1, T0.plusMillis(9));
        s.end(at(1));
        assertThat(s.focusedSecondsAt(at(1))).isEqualTo(60);
        assertThat(started().focusedSecondsAt(T0.plusMillis(1_400))).isEqualTo(1);
    }

    @Test
    void pausedTimeIsNotFocusTime() {
        FocusSession s = started();
        s.pause(at(10));
        assertThat(s.focusedSecondsAt(at(15))).as("frozen while paused").isEqualTo(600);
        s.resume(at(15));
        assertThat(s.focusedSecondsAt(at(25))).isEqualTo(20 * 60);
        s.pause(at(25));
        s.resume(at(30));
        s.end(at(32));
        assertThat(s.getStatus()).isEqualTo(FocusStatus.COMPLETED);
        assertThat(s.focusedSecondsAt(at(500))).as("fixed once ended").isEqualTo(22 * 60);
    }

    @Test
    void endingWhilePausedStopsAtThePause() {
        FocusSession s = started();
        s.pause(at(20));
        s.end(at(45));
        assertThat(s.focusedSecondsAt(at(45))).isEqualTo(20 * 60);
        assertThat(s.getPausedAt()).isNull();
    }

    @Test
    void rejectsInvalidTransitions() {
        FocusSession s = started();
        assertThatThrownBy(() -> s.resume(at(1))).isInstanceOf(ConflictException.class);
        s.pause(at(1));
        assertThatThrownBy(() -> s.pause(at(2))).isInstanceOf(ConflictException.class);
        s.end(at(3));
        assertThatThrownBy(() -> s.end(at(4))).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> s.pause(at(4))).isInstanceOf(ConflictException.class);
    }

    @Test
    void abandonedSessionsCountNoFocusTimeInStorage() {
        FocusSession s = started();
        s.pause(at(5));
        s.abandon(at(300));
        assertThat(s.getStatus()).isEqualTo(FocusStatus.ABANDONED);
        assertThat(s.getPausedAt()).isNull();
        assertThat(s.getEndedAt()).isEqualTo(at(300));
    }
}
