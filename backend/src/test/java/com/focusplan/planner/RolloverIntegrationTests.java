package com.focusplan.planner;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.planner.PlannerDtos.TaskRequest;
import com.focusplan.support.IntegrationTest;
import com.focusplan.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class RolloverIntegrationTests extends IntegrationTest {

    @Autowired UserRepository users;
    @Autowired TaskRepository tasks;
    @Autowired TaskService taskService;
    @Autowired TransactionTemplate tx;
    @Autowired RolloverService rollover;

    private RolloverService rolloverAt(String instant) {
        return new RolloverService(users, tasks, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    private UUID task(TestUser user, String title, LocalDate date) {
        return taskService.create(user.id(), new TaskRequest(title, null, date, null, null, null)).id();
    }

    private Task load(UUID id) {
        return tasks.findById(id).orElseThrow();
    }

    @Test
    void rollsOverOnlyOnceMidnightPassesInTheUsersOwnTimeZone() {
        TestUser kolkata = newUser("Asia/Kolkata");       // UTC+05:30
        TestUser losAngeles = newUser("America/Los_Angeles"); // UTC-08:00 in March 2027 before DST
        LocalDate march1 = LocalDate.parse("2027-03-01");
        UUID kolkataTask = task(kolkata, "Kolkata task", march1);
        UUID laTask = task(losAngeles, "LA task", march1);

        // 2027-03-01T19:00Z is 00:30 on March 2nd in Kolkata, but still 11:00 on March 1st in LA.
        tx.executeWithoutResult(s -> rolloverAt("2027-03-01T19:00:00Z").rollOverAll());

        assertThat(load(kolkataTask).getPlannedDate()).hasToString("2027-03-02");
        assertThat(load(kolkataTask).getRolledOverCount()).isEqualTo(1);
        assertThat(load(laTask).getPlannedDate()).hasToString("2027-03-01");
        assertThat(load(laTask).getRolledOverCount()).isZero();

        // Running again at the same moment changes nothing.
        tx.executeWithoutResult(s -> rolloverAt("2027-03-01T19:05:00Z").rollOverAll());
        assertThat(load(kolkataTask).getRolledOverCount()).isEqualTo(1);
    }

    @Test
    void onlyUnfinishedTasksRollAndMissedDaysAreCounted() {
        TestUser user = newUser("UTC");
        LocalDate march1 = LocalDate.parse("2027-03-01");
        UUID todo = task(user, "Still to do", march1);
        UUID done = task(user, "Done", march1);
        UUID skipped = task(user, "Skipped", march1);
        UUID future = task(user, "Future", LocalDate.parse("2027-03-10"));
        taskService.complete(user.id(), done);
        taskService.skip(user.id(), skipped);

        // Job didn't run for three days.
        tx.executeWithoutResult(s -> rolloverAt("2027-03-04T00:10:00Z").rollOverAll());

        assertThat(load(todo).getPlannedDate()).hasToString("2027-03-04");
        assertThat(load(todo).getRolledOverCount()).isEqualTo(3);
        assertThat(load(done).getPlannedDate()).isEqualTo(march1);
        assertThat(load(skipped).getPlannedDate()).isEqualTo(march1);
        assertThat(load(future).getPlannedDate()).hasToString("2027-03-10");
        assertThat(load(future).getRolledOverCount()).isZero();
    }

    /** The way the scheduler calls it: through the bean, with no transaction around it. */
    @Test
    void theScheduledEntryPointRunsInItsOwnTransaction() {
        TestUser user = newUser("UTC");
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        UUID yesterdays = task(user, "From yesterday", today.minusDays(1));

        rollover.scheduledRollover();

        assertThat(load(yesterdays).getPlannedDate()).isEqualTo(today);
    }
}
