package com.focusplan.common.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TimezoneValidatorTest {

    private final TimezoneValidator validator = new TimezoneValidator();

    @ParameterizedTest
    @ValueSource(strings = {"UTC", "Europe/London", "Asia/Kolkata", "America/New_York"})
    void acceptsIanaZones(String zone) {
        assertThat(validator.isValid(zone, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Mars/Olympus", "+05:30", "GMT+5", "europe/london"})
    void rejectsEverythingElse(String zone) {
        assertThat(validator.isValid(zone, null)).isFalse();
    }

    @org.junit.jupiter.api.Test
    void nullIsLeftToNotBlank() {
        assertThat(validator.isValid(null, null)).isTrue();
    }
}
