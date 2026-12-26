package com.focusplan.telegram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.focusplan.common.error.BadRequestException;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.TaskPriority;
import com.focusplan.planner.TaskStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class StartRequestTest {

    static TaskResponse task(String title, TaskStatus status) {
        return new TaskResponse(UUID.randomUUID(), title, null, LocalDate.EPOCH, null, null, status, TaskPriority.MEDIUM,
                null, 0, 0, null, Instant.EPOCH);
    }

    private static final List<TaskResponse> OPEN = List.of(task("Write essay", TaskStatus.TODO),
            task("Chapter 5", TaskStatus.TODO), task("Chapter 6 notes", TaskStatus.TODO));

    @ParameterizedTest
    @CsvSource({
        "1 40,              Write essay,     40",
        "#2 15,             Chapter 5,       15",
        "3,                 Chapter 6 notes, 25",
        "write essay 50,    Write essay,     50",
        "essay 25m,         Write essay,     25",
        "essay 30 min,      Write essay,     30",
        "'  ESSAY   10 ',   Write essay,     10",
        "Chapter 5,         Chapter 5,       25",
        "chapter 5 45,      Chapter 5,       45",
        "notes,             Chapter 6 notes, 25"
    })
    void findsAnOpenTaskByNumberOrName(String args, String title, int minutes) {
        StartRequest request = StartRequest.parse(args, OPEN);
        assertThat(request.existing().title()).isEqualTo(title);
        assertThat(request.newTitle()).isNull();
        assertThat(request.minutes()).isEqualTo(minutes);
    }

    @Test
    void anUnknownNameBecomesANewTask() {
        assertThat(StartRequest.parse("Call the bank 10", OPEN)).isEqualTo(new StartRequest(null, "Call the bank", 10));
        assertThat(StartRequest.parse("Read 1984 60", List.of())).isEqualTo(new StartRequest(null, "Read 1984", 60));
    }

    @Test
    void asksWhichOneWhenSeveralMatch() {
        assertThatThrownBy(() -> StartRequest.parse("chapter 20", OPEN)).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("/start 2 20  (Chapter 5)").hasMessageContaining("/start 3 20  (Chapter 6 notes)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"9", "0 25", "essay 0", "essay 241", "Read 1984"})
    void refusesNumbersThatCannotBeRight(String args) {
        assertThatThrownBy(() -> StartRequest.parse(args, OPEN)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void refusesANameThatIsTooLong() {
        assertThatThrownBy(() -> StartRequest.parse("x".repeat(301), OPEN)).isInstanceOf(BadRequestException.class);
    }
}
