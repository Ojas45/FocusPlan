package com.focusplan.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.rooms.RoomDtos.PresenceView;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class RoomUnitTest {

    @Test
    void inviteCodesAreUnambiguousAndForgiving() {
        for (int i = 0; i < 200; i++) {
            assertThat(InviteCodes.generate()).hasSize(8).doesNotContain("0", "O", "1", "I", "L");
        }
        assertThat(InviteCodes.normalize(" abcd-efgh ")).isEqualTo("ABCDEFGH");
    }

    @Test
    void displayNamesNeverShowTheDomain() {
        assertThat(RoomMembers.displayName("ada.lovelace@example.com")).isEqualTo("ada.lovelace");
        assertThat(RoomMembers.displayName("x".repeat(60) + "@example.com")).hasSize(40);
    }

    @Test
    void timerPhasesAlternateAndEndAfterTheLastFocus() {
        Instant t0 = Instant.parse("2027-03-01T09:00:00Z");
        var focus1 = new RoomTimerService.State("FOCUS", 1, 2, 25, 5, t0, t0.plusSeconds(1500));
        var break1 = focus1.next();
        assertThat(break1.phase()).isEqualTo("BREAK");
        assertThat(break1.phaseEndsAt()).isEqualTo(t0.plusSeconds(1800));
        var focus2 = break1.next();
        assertThat(focus2.phase()).isEqualTo("FOCUS");
        assertThat(focus2.round()).isEqualTo(2);
        assertThat(focus2.phaseEndsAt()).isEqualTo(t0.plusSeconds(3300));
        assertThat(focus2.next()).isNull();
    }

    @Test
    void presenceCountsDownWhileFocusingButNotWhilePaused() {
        Instant at = Instant.parse("2027-03-01T09:00:00Z");
        PresenceView focusing = PresenceService.view(
                new PresenceService.Entry("FOCUSING", "Spec", 25, 600, at), at.plusSeconds(60));
        assertThat(focusing.focusedSeconds()).isEqualTo(660);
        assertThat(focusing.remainingSeconds()).isEqualTo(840);
        PresenceView paused = PresenceService.view(
                new PresenceService.Entry("PAUSED", "Spec", 25, 600, at), at.plusSeconds(60));
        assertThat(paused.remainingSeconds()).isEqualTo(900);
    }
}
