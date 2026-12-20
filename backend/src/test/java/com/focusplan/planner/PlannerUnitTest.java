package com.focusplan.planner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.focusplan.common.error.BadRequestException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlannerUnitTest {

    private static final Instant NOW = Instant.parse("2027-03-01T10:00:00Z");
    private static final LocalDate DAY = LocalDate.parse("2027-03-01");

    @Test
    void dateRangeAcceptsUpToSixtyTwoDays() {
        assertThat(DateRange.of(DAY, DAY).to()).isEqualTo(DAY);
        assertThat(DateRange.of(DAY, DAY.plusDays(61))).isNotNull();
        assertThatThrownBy(() -> DateRange.of(DAY, DAY.plusDays(62))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> DateRange.of(DAY, DAY.minusDays(1))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> DateRange.of(null, DAY)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void taskStatusTransitions() {
        Task task = new Task(UUID.randomUUID(), "Write", DAY, 0, NOW);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);

        task.complete(NOW);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.DONE);
        assertThat(task.getCompletedAt()).isEqualTo(NOW);

        task.skip(NOW);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.SKIPPED);
        assertThat(task.getCompletedAt()).isNull();

        task.reopen(NOW);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);
    }

    @Test
    void manualMoveDoesNotCountAsRollover() {
        Task task = new Task(UUID.randomUUID(), "Write", DAY, 0, NOW);
        task.moveTo(DAY.plusDays(2), 3, NOW);
        assertThat(task.getPlannedDate()).isEqualTo(DAY.plusDays(2));
        assertThat(task.getPosition()).isEqualTo(3);
        assertThat(task.getRolledOverCount()).isZero();
    }
}
