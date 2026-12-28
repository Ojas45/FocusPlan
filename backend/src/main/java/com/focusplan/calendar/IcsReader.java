package com.focusplan.calendar;

import biweekly.ICalendar;
import biweekly.component.VEvent;
import biweekly.io.TimezoneAssignment;
import biweekly.io.text.ICalReader;
import biweekly.property.DateStart;
import biweekly.property.RecurrenceRule;
import biweekly.util.Frequency;
import biweekly.util.com.google.ical.compat.javautil.DateIterator;
import com.focusplan.common.error.BadRequestException;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Works out when someone is busy from an iCalendar file. Pure. */
final class IcsReader {

    private static final Logger log = LoggerFactory.getLogger(IcsReader.class);
    static final int MAX_BUSY = 1000;
    private static final int MAX_TITLE = 200;

    /** At most a day long and within one local day. */
    record Busy(String title, Instant start, Instant end) {}

    /** @param name the calendar's own name, or null */
    record Calendar(String name, List<Busy> busy) {}

    private IcsReader() {}

    /**
     * Meetings overlapping [from, to), with repeats written out. All-day events, cancelled ones and ones marked "free"
     * don't make anyone busy.
     *
     * @param zone the user's, for times without a time zone and for splitting at midnight
     */
    static Calendar read(String ics, ZoneId zone, Instant from, Instant to) {
        ICalendar calendar = parse(ics, zone);
        List<VEvent> events = calendar.getEvents();
        // A changed or cancelled occurrence comes as its own event that names the one it replaces.
        Map<String, Set<Instant>> replaced = new HashMap<>();
        for (VEvent e : events) {
            if (e.getRecurrenceId() != null && e.getRecurrenceId().getValue() != null && e.getUid() != null) {
                replaced.computeIfAbsent(e.getUid().getValue(), k -> new HashSet<>())
                        .add(e.getRecurrenceId().getValue().toInstant());
            }
        }
        List<Busy> busy = new ArrayList<>();
        int unreadable = 0;
        for (VEvent e : events) {
            try {
                Set<Instant> skip = e.getRecurrenceId() != null || e.getUid() == null ? Set.of()
                        : replaced.getOrDefault(e.getUid().getValue(), Set.of());
                addTimes(e, calendar, zone, from, to, skip, busy);
            } catch (RuntimeException ex) {
                unreadable++; // One odd event shouldn't hide the rest.
            }
            if (busy.size() >= MAX_BUSY) break;
        }
        if (unreadable > 0) {
            log.info("Skipped {} calendar event(s) that couldn't be read", unreadable);
        }
        busy.sort(Comparator.comparing(Busy::start));
        var name = calendar.getExperimentalProperty("X-WR-CALNAME");
        return new Calendar(name == null || name.getValue() == null || name.getValue().isBlank() ? null
                : name.getValue().strip(), busy);
    }

    private static ICalendar parse(String ics, ZoneId zone) {
        ICalendar calendar = null;
        if (ics.stripLeading().regionMatches(true, 0, "BEGIN:VCALENDAR", 0, 15) || ics.startsWith("\uFEFFBEGIN:VCALENDAR")) {
            try (ICalReader reader = new ICalReader(ics.startsWith("\uFEFF") ? ics.substring(1) : ics)) {
                reader.setDefaultTimezone(TimeZone.getTimeZone(zone));
                calendar = reader.readNext();
            } catch (IOException | RuntimeException e) {
                calendar = null;
            }
        }
        if (calendar == null) {
            throw new BadRequestException("This link doesn't lead to a calendar. In your calendar's settings, copy the "
                    + "private link in iCal (ICS) format.");
        }
        return calendar;
    }

    private static void addTimes(VEvent e, ICalendar calendar, ZoneId zone, Instant from, Instant to, Set<Instant> skip,
            List<Busy> busy) {
        DateStart start = e.getDateStart();
        if (start == null || start.getValue() == null || !start.getValue().hasTime()) return;
        if (e.getStatus() != null && e.getStatus().isCancelled()) return;
        if (e.getTransparency() != null && e.getTransparency().isTransparent()) return;
        Duration length = length(e);
        if (length.isZero() || length.isNegative()) return;
        String title = title(e);

        RecurrenceRule rule = e.getRecurrenceRule();
        if (rule == null && e.getRecurrenceDates().isEmpty()) {
            add(title, start.getValue().toInstant(), length, zone, from, to, busy);
            return;
        }
        if (rule != null && rule.getValue() != null && (rule.getValue().getFrequency() == Frequency.SECONDLY
                || rule.getValue().getFrequency() == Frequency.MINUTELY)) {
            return; // Not a meeting, and endless to work through.
        }
        DateIterator times = e.getDateIterator(zoneOf(start, calendar, zone));
        times.advanceTo(Date.from(from.minus(length)));
        while (times.hasNext() && busy.size() < MAX_BUSY) {
            Instant at = times.next().toInstant();
            if (!at.isBefore(to)) break;
            if (!skip.contains(at)) add(title, at, length, zone, from, to, busy);
        }
    }

    /** Repeats follow the clock where the event was made, so "9:00 every Monday" stays at 9:00 across summer time. */
    private static TimeZone zoneOf(DateStart start, ICalendar calendar, ZoneId zone) {
        if (calendar.getTimezoneInfo().isFloating(start)) return TimeZone.getTimeZone(zone);
        TimezoneAssignment assigned = calendar.getTimezoneInfo().getTimezone(start);
        return assigned == null ? TimeZone.getTimeZone("UTC") : assigned.getTimeZone();
    }

    private static Duration length(VEvent e) {
        Instant start = e.getDateStart().getValue().toInstant();
        if (e.getDateEnd() != null && e.getDateEnd().getValue() != null) {
            return Duration.between(start, e.getDateEnd().getValue().toInstant());
        }
        if (e.getDuration() != null && e.getDuration().getValue() != null) {
            return Duration.ofMillis(e.getDuration().getValue().toMillis());
        }
        return Duration.ZERO;
    }

    private static String title(VEvent e) {
        String summary = e.getSummary() == null ? null : e.getSummary().getValue();
        if (summary == null || summary.isBlank()) return "Busy";
        String line = summary.replaceAll("\\s+", " ").strip();
        return line.length() <= MAX_TITLE ? line : line.substring(0, MAX_TITLE - 1) + "…";
    }

    /** Cut to the window and split at local midnights, since the schedule is shown day by day. */
    private static void add(String title, Instant start, Duration length, ZoneId zone, Instant from, Instant to,
            List<Busy> busy) {
        Instant end = min(start.plus(length), to);
        Instant at = start.isBefore(from) ? from : start;
        while (at.isBefore(end) && busy.size() < MAX_BUSY) {
            Instant midnight = at.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant();
            Instant pieceEnd = min(end, midnight);
            busy.add(new Busy(title, at, pieceEnd));
            at = pieceEnd;
        }
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}
