package com.focusplan.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.focusplan.calendar.IcsReader.Busy;
import com.focusplan.common.error.BadRequestException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

class IcsReaderTest {

    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final ZoneId UTC = ZoneId.of("UTC");
    /** London's clocks go back on Sunday 25 October 2026. */
    private static final Instant FROM = Instant.parse("2026-10-19T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-11-02T00:00:00Z");

    private static final String LONDON = """
            BEGIN:VTIMEZONE
            TZID:Europe/London
            BEGIN:DAYLIGHT
            TZOFFSETFROM:+0000
            TZOFFSETTO:+0100
            TZNAME:BST
            DTSTART:19700329T010000
            RRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=-1SU
            END:DAYLIGHT
            BEGIN:STANDARD
            TZOFFSETFROM:+0100
            TZOFFSETTO:+0000
            TZNAME:GMT
            DTSTART:19701025T020000
            RRULE:FREQ=YEARLY;BYMONTH=10;BYDAY=-1SU
            END:STANDARD
            END:VTIMEZONE
            """;

    private static IcsReader.Calendar read(ZoneId zone, String body) {
        String ics = "BEGIN:VCALENDAR\nVERSION:2.0\nPRODID:test\nX-WR-CALNAME:Work\n" + body + "END:VCALENDAR\n";
        return IcsReader.read(ics.replace("\n", "\r\n"), zone, FROM, TO);
    }

    private static String event(String lines) {
        return "BEGIN:VEVENT\n" + lines + "END:VEVENT\n";
    }

    @Test
    void readsMeetingsAndTheCalendarsName() {
        IcsReader.Calendar calendar = read(UTC, event("UID:1\nSUMMARY:Stand-up\nDTSTART:20261020T090000Z\nDTEND:20261020T093000Z\n")
                + event("UID:2\nDTSTART:20261020T080000Z\nDURATION:PT1H\n"));
        assertThat(calendar.name()).isEqualTo("Work");
        assertThat(calendar.busy()).containsExactly(
                new Busy("Busy", Instant.parse("2026-10-20T08:00:00Z"), Instant.parse("2026-10-20T09:00:00Z")),
                new Busy("Stand-up", Instant.parse("2026-10-20T09:00:00Z"), Instant.parse("2026-10-20T09:30:00Z")));
    }

    @Test
    void ignoresWhatDoesNotMakeYouBusy() {
        String at = "DTSTART:20261020T090000Z\nDTEND:20261020T093000Z\n";
        assertThat(read(UTC, event("UID:1\nSUMMARY:Birthday\nDTSTART;VALUE=DATE:20261020\nDTEND;VALUE=DATE:20261021\n")
                + event("UID:2\nSTATUS:CANCELLED\n" + at)
                + event("UID:3\nTRANSP:TRANSPARENT\n" + at)
                + event("UID:4\nDTSTART:20261020T090000Z\n")
                + event("UID:5\nRRULE:FREQ=SECONDLY\n" + at)
                + event("UID:6\nDTSTART:20250101T090000Z\nDTEND:20250101T100000Z\n")).busy()).isEmpty();
    }

    @Test
    void repeatsKeepTheirLocalTimeAcrossAClockChange() {
        List<Busy> busy = read(KOLKATA, LONDON + event("UID:1\nSUMMARY:Weekly\nDTSTART;TZID=Europe/London:20260105T090000\n"
                + "DTEND;TZID=Europe/London:20260105T100000\nRRULE:FREQ=WEEKLY;BYDAY=MO\n")).busy();
        assertThat(busy).extracting(Busy::start)
                .containsExactly(Instant.parse("2026-10-19T08:00:00Z"), Instant.parse("2026-10-26T09:00:00Z"));
    }

    @Test
    void removedAndMovedOccurrencesAreRespected() {
        String daily = "UID:1\nSUMMARY:Daily\nDTSTART:20261019T090000Z\nDTEND:20261019T093000Z\nRRULE:FREQ=DAILY;COUNT=4\n"
                + "EXDATE:20261020T090000Z\n";
        String moved = "UID:1\nSUMMARY:Daily (moved)\nRECURRENCE-ID:20261021T090000Z\nDTSTART:20261021T150000Z\n"
                + "DTEND:20261021T153000Z\n";
        assertThat(read(UTC, event(daily) + event(moved)).busy()).extracting(Busy::start).containsExactly(
                Instant.parse("2026-10-19T09:00:00Z"), Instant.parse("2026-10-21T15:00:00Z"),
                Instant.parse("2026-10-22T09:00:00Z"));
    }

    @Test
    void timesWithoutAZoneAreTheUsersAndNightsAreSplitAtMidnight() {
        List<Busy> busy = read(KOLKATA, event("UID:1\nSUMMARY:Night shift\nDTSTART:20261020T220000\nDTEND:20261021T060000\n")).busy();
        assertThat(busy).containsExactly(
                new Busy("Night shift", Instant.parse("2026-10-20T16:30:00Z"), Instant.parse("2026-10-20T18:30:00Z")),
                new Busy("Night shift", Instant.parse("2026-10-20T18:30:00Z"), Instant.parse("2026-10-21T00:30:00Z")));
    }

    @Test
    void anEndlessCalendarIsCapped() {
        assertThat(read(UTC, event("UID:1\nDTSTART:20200101T000000Z\nDTEND:20200101T000500Z\nRRULE:FREQ=HOURLY\n")
                + event("UID:2\nDTSTART:20200101T003000Z\nDTEND:20200101T003500Z\nRRULE:FREQ=HOURLY\n")
                + event("UID:3\nDTSTART:20200101T004000Z\nDTEND:20200101T004500Z\nRRULE:FREQ=HOURLY\n")
                + event("UID:4\nDTSTART:20200101T005000Z\nDTEND:20200101T005500Z\nRRULE:FREQ=HOURLY\n")).busy())
                .hasSize(IcsReader.MAX_BUSY);
    }

    @Test
    void refusesWhatIsNotACalendar() {
        assertThatThrownBy(() -> IcsReader.read("<!doctype html><title>Sign in</title>", UTC, FROM, TO))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("iCal");
    }
}
