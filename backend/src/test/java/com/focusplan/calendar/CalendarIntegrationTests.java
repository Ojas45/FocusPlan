package com.focusplan.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.focusplan.ai.chat.PlannerSnapshot;
import com.focusplan.calendar.CalendarDtos.FeedResponse;
import com.focusplan.calendar.CalendarDtos.ImportView;
import com.focusplan.common.error.BadRequestException;
import com.focusplan.planner.PlannerDtos.TimeBlockResponse;
import com.focusplan.support.IntegrationTest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class CalendarIntegrationTests extends IntegrationTest {

    private static final ParameterizedTypeReference<List<TimeBlockResponse>> BLOCKS = new ParameterizedTypeReference<>() {};
    private static final String LINK = "https://calendar.google.com/calendar/ical/someone/private-secret/basic.ics";

    @MockitoBean CalendarFetcher fetcher;
    @Autowired CalendarImportService imports;
    @Autowired PlannerSnapshot snapshot;
    @Autowired JdbcClient jdbc;

    private final LocalDate tomorrow = LocalDate.now(ZoneOffset.UTC).plusDays(1);

    private Instant at(int hour) {
        return tomorrow.atTime(hour, 0).toInstant(ZoneOffset.UTC);
    }

    private String meeting(String title, int from, int to) {
        String day = tomorrow.format(DateTimeFormatter.BASIC_ISO_DATE);
        return "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:x\r\nX-WR-CALNAME:Work\r\nBEGIN:VEVENT\r\nUID:1\r\nSUMMARY:" + title
                + "\r\nDTSTART:%sT%02d0000Z\r\nDTEND:%sT%02d0000Z\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n".formatted(day, from, day, to);
    }

    private ImportView add(TestUser user) {
        return post(user, "/api/v1/calendars/imports", Map.of("url", LINK)).expectStatus().isCreated()
                .expectBody(ImportView.class).returnResult().getResponseBody();
    }

    private void task(TestUser user, String title) {
        post(user, "/api/v1/tasks", Map.of("title", title, "plannedDate", tomorrow.toString(), "estimatedMinutes", 60))
                .expectStatus().isCreated();
    }

    private List<TimeBlockResponse> blocks(TestUser user) {
        return get(user, "/api/v1/time-blocks?from=" + tomorrow + "&to=" + tomorrow)
                .expectStatus().isOk().expectBody(BLOCKS).returnResult().getResponseBody();
    }

    private void makeDue(UUID calendar) {
        jdbc.sql("UPDATE calendar_imports SET next_sync_at = now() - interval '1 minute' WHERE id = :id")
                .param("id", calendar).update();
    }

    @Test
    void meetingsBecomeBusyTimeThatOnlyTheCalendarCanChange() {
        TestUser ada = newUser();
        when(fetcher.fetch(any())).thenReturn(meeting("Secret merger", 9, 11));
        ImportView calendar = add(ada);
        assertThat(calendar.name()).isEqualTo("Work");
        assertThat(calendar.upcoming()).isEqualTo(1);
        assertThat(calendar.lastSyncedAt()).isNotNull();

        TimeBlockResponse block = blocks(ada).getFirst();
        assertThat(block.kind()).hasToString("BUSY");
        assertThat(block.calendarId()).isEqualTo(calendar.id());
        delete(ada, "/api/v1/time-blocks/" + block.id()).expectStatus().isEqualTo(409);

        assertThat(snapshot.take(ada.id()).text()).as("titles stay out of what the AI gets")
                .contains("BUSY (from their calendar)").doesNotContain("Secret merger");

        String list = get(ada, "/api/v1/calendars").expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
        assertThat(list).contains("Work").doesNotContain("private-secret");

        post(ada, "/api/v1/calendars/imports", Map.of("url", LINK)).expectStatus().isEqualTo(409);

        TestUser bob = newUser();
        post(bob, "/api/v1/calendars/imports/" + calendar.id() + "/sync", Map.of()).expectStatus().isNotFound();
        delete(bob, "/api/v1/calendars/imports/" + calendar.id()).expectStatus().isNotFound();

        delete(ada, "/api/v1/calendars/imports/" + calendar.id()).expectStatus().isNoContent();
        assertThat(blocks(ada)).isEmpty();
    }

    @Test
    void aNewMeetingMovesWhatTheSchedulerPlanned() {
        TestUser ada = newUser();
        task(ada, "Write report");
        post(ada, "/api/v1/schedule/auto", Map.of("days", 3, "dryRun", false)).expectStatus().isOk();
        assertThat(blocks(ada).getFirst().startAt()).isEqualTo(at(9));

        when(fetcher.fetch(any())).thenReturn(meeting("Lecture", 9, 11));
        ImportView calendar = add(ada);
        assertThat(blocks(ada)).filteredOn(TimeBlockResponse::auto).extracting(TimeBlockResponse::startAt)
                .containsExactly(at(11));

        when(fetcher.fetch(any())).thenReturn(meeting("Lecture", 11, 13));
        makeDue(calendar.id());
        imports.syncDue();
        assertThat(blocks(ada)).filteredOn(b -> !b.auto()).extracting(TimeBlockResponse::startAt).containsExactly(at(11));
        assertThat(blocks(ada)).filteredOn(TimeBlockResponse::auto).extracting(TimeBlockResponse::startAt)
                .containsExactly(at(9));
    }

    @Test
    void aFailedSyncKeepsTheLastGoodCopyAndSaysWhy() {
        TestUser ada = newUser();
        when(fetcher.fetch(any())).thenReturn(meeting("Lecture", 9, 11));
        ImportView calendar = add(ada);

        when(fetcher.fetch(any())).thenThrow(new BadRequestException("Couldn't reach the calendar. Try again later."));
        makeDue(calendar.id());
        imports.syncDue();
        assertThat(imports.list(ada.id()).getFirst().lastError()).isEqualTo("Couldn't reach the calendar. Try again later.");
        assertThat(blocks(ada)).hasSize(1);

        org.mockito.Mockito.reset(fetcher);
        when(fetcher.fetch(any())).thenReturn(meeting("Lecture", 9, 11));
        post(ada, "/api/v1/calendars/imports/" + calendar.id() + "/sync", Map.of()).expectStatus().isOk()
                .expectBody().jsonPath("$.lastError").doesNotExist();
    }

    @Test
    void aWrongLinkIsNeverFetchedOrSaved() {
        TestUser ada = newUser();
        post(ada, "/api/v1/calendars/imports", Map.of("url", "https://localhost:8080/x.ics")).expectStatus().isBadRequest();
        verify(fetcher, never()).fetch(any());
        when(fetcher.fetch(any())).thenReturn("<html>Sign in</html>");
        post(ada, "/api/v1/calendars/imports", Map.of("url", LINK)).expectStatus().isBadRequest();
        assertThat(imports.list(ada.id())).isEmpty();
    }

    @Test
    void thePrivateLinkShowsThePlanUntilItIsReplacedOrTurnedOff() {
        TestUser ada = newUser();
        task(ada, "Call the bank");
        task(ada, "Write report; part 1");
        when(fetcher.fetch(any())).thenReturn(meeting("Lecture", 9, 11));
        add(ada);
        post(ada, "/api/v1/time-blocks", Map.of("title", "Deep work", "startAt", at(14).toString(),
                "endAt", at(15).toString())).expectStatus().isCreated();

        String first = createFeed(ada);
        String ics = rest.get().uri(first).exchange().expectStatus().isOk()
                .expectHeader().valueMatches("Content-Type", "text/calendar.*")
                .expectBody(String.class).returnResult().getResponseBody();
        String day = tomorrow.format(DateTimeFormatter.BASIC_ISO_DATE);
        assertThat(ics).startsWith("BEGIN:VCALENDAR").contains("SUMMARY:Deep work", "DTSTART:" + day + "T140000Z",
                "SUMMARY:Call the bank", "DTSTART;VALUE=DATE:" + day, "SUMMARY:Write report\\; part 1")
                .doesNotContain("Lecture");
        get(ada, "/api/v1/calendars").expectBody().jsonPath("$.feedOn").isEqualTo(true);

        String second = createFeed(ada);
        rest.get().uri(first).exchange().expectStatus().isNotFound();
        rest.get().uri(second).exchange().expectStatus().isOk();

        delete(ada, "/api/v1/calendars/feed").expectStatus().isNoContent();
        rest.get().uri(second).exchange().expectStatus().isNotFound();
        rest.get().uri("/api/v1/calendars").exchange().expectStatus().isUnauthorized();
    }

    private String createFeed(TestUser user) {
        return post(user, "/api/v1/calendars/feed", Map.of()).expectStatus().isOk()
                .expectBody(FeedResponse.class).returnResult().getResponseBody().path();
    }
}
