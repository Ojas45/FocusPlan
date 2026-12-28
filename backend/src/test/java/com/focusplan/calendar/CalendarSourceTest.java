package com.focusplan.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.focusplan.common.error.BadRequestException;
import java.io.ByteArrayInputStream;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CalendarSourceTest {

    @Test
    void acceptsTheBigCalendarServices() {
        assertThat(CalendarSource.of(CalendarSource.address("https://calendar.google.com/calendar/ical/x/private-y/basic.ics")))
                .isEqualTo(CalendarSource.GOOGLE);
        assertThat(CalendarSource.address(" webcal://p12-caldav.icloud.com/published/2/abc "))
                .isEqualTo(URI.create("https://p12-caldav.icloud.com/published/2/abc"));
        assertThat(CalendarSource.of(URI.create("https://outlook.office365.com/owa/calendar/x/calendar.ics")))
                .isEqualTo(CalendarSource.OUTLOOK);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://calendar.google.com/x.ics", "https://localhost/x.ics", "https://169.254.169.254/latest",
        "https://calendar.google.com.evil.example/x.ics", "https://evil-icloud.com/x", "https://calendar.google.com:8443/x",
        "https://calendar.google.com@evil.example/x", "https://me@calendar.google.com/x", "file:///etc/passwd", "hello there", ""})
    void refusesEverythingElse(String address) {
        assertThatThrownBy(() -> CalendarSource.address(address)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void refusesAHugeFile() {
        assertThatThrownBy(() -> CalendarFetcher.read(new ByteArrayInputStream(new byte[5 * 1024 * 1024 + 1])))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("too big");
    }
}
