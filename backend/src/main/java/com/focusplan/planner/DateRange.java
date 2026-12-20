package com.focusplan.planner;

import com.focusplan.common.error.BadRequestException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** An inclusive range of calendar days, capped so a single request can't scan years of data. */
public record DateRange(LocalDate from, LocalDate to) {

    public static final int MAX_DAYS = 62;

    public static DateRange of(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new BadRequestException("Both 'from' and 'to' dates are required");
        }
        if (to.isBefore(from)) {
            throw new BadRequestException("'to' must be on or after 'from'");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
            throw new BadRequestException("Date range can cover at most " + MAX_DAYS + " days");
        }
        return new DateRange(from, to);
    }
}
