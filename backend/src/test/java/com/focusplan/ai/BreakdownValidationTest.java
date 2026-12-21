package com.focusplan.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.ai.AiDtos.BreakdownRequest;
import com.focusplan.ai.AiDtos.ModelBreakdown;
import com.focusplan.ai.AiDtos.ModelTask;
import com.focusplan.ai.EstimateCalibration.Calibration;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class BreakdownValidationTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 3, 1);
    private static final LocalDate DEADLINE = LocalDate.of(2027, 3, 10);

    private static List<String> problems(ModelTask... tasks) {
        return BreakdownService.problems(new ModelBreakdown(List.of(tasks)), TODAY, DEADLINE);
    }

    @Test
    void aGoodAnswerHasNoProblems() {
        assertThat(problems(new ModelTask("Outline the essay", 45, "HIGH", "2027-03-01"),
                new ModelTask("Write the draft", 180, "MEDIUM", "2027-03-10"))).isEmpty();
    }

    @Test
    void everyBadFieldIsReported() {
        assertThat(problems(new ModelTask(" ", 2, "URGENT", "tomorrow"))).hasSize(4);
        assertThat(problems(new ModelTask("Write", 600, "LOW", "2027-03-11")))
                .anyMatch(p -> p.contains("between 5 and 480"))
                .anyMatch(p -> p.contains("outside 2027-03-01 to 2027-03-10"));
        assertThat(problems(new ModelTask("Write", null, null, null))).hasSize(3);
        assertThat(problems(new ModelTask("x".repeat(301), 30, "LOW", "2027-03-02"))).hasSize(1);
    }

    @Test
    void tooManyOrNoTasksAreProblems() {
        assertThat(BreakdownService.problems(new ModelBreakdown(List.of()), TODAY, DEADLINE)).isNotEmpty();
        assertThat(BreakdownService.problems(new ModelBreakdown(null), TODAY, DEADLINE)).isNotEmpty();
        List<ModelTask> many = Collections.nCopies(13, new ModelTask("Read", 30, "LOW", "2027-03-02"));
        assertThat(BreakdownService.problems(new ModelBreakdown(many), TODAY, DEADLINE))
                .containsExactly("There were 13 tasks; give at most 12.");
    }

    @Test
    void thePromptFencesTheUsersTextAndGivesTheDates() {
        String prompt = BreakdownService.prompt(
                new BreakdownRequest("  Pass the stats exam ", "Chapters 1-6 left", DEADLINE, null), TODAY);
        assertThat(prompt).contains("Today is Monday 2027-03-01").contains("Deadline: Wednesday 2027-03-10")
                .contains("<goal>\nPass the stats exam\n</goal>").contains("<details>\nChapters 1-6 left\n</details>");
        assertThat(BreakdownService.prompt(new BreakdownRequest("Run 5k", " ", DEADLINE, null), TODAY))
                .doesNotContain("<details>");
    }

    @Test
    void calibrationNeedsAFewSamplesAndIsPulledTowardOne() {
        assertThat(EstimateCalibration.calibrate(0, 0)).isEqualTo(new Calibration(1.0, 0));
        assertThat(EstimateCalibration.calibrate(2, 3.0).ratio()).as("too few samples").isEqualTo(1.0);
        assertThat(EstimateCalibration.calibrate(5, 2.0).ratio()).isEqualTo(1.5);
        assertThat(EstimateCalibration.calibrate(45, 0.6).ratio()).isEqualTo(0.64);
        assertThat(EstimateCalibration.calibrate(500, 10.0).ratio()).as("clamped").isEqualTo(2.5);
        assertThat(EstimateCalibration.calibrate(500, 0.1).ratio()).as("clamped").isEqualTo(0.5);
    }

    @Test
    void adjustedEstimatesAreRoundedToFiveMinutesWithinBounds() {
        Calibration slow = new Calibration(1.5, 10);
        assertThat(slow.adjust(30)).isEqualTo(45);
        assertThat(slow.adjust(25)).isEqualTo(40);
        assertThat(slow.adjust(1200)).isEqualTo(1440);
        assertThat(new Calibration(0.5, 10).adjust(5)).isEqualTo(5);
        assertThat(Calibration.NONE.adjust(42)).isEqualTo(40);
    }
}
