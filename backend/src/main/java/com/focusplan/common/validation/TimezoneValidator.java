package com.focusplan.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.ZoneId;

public class TimezoneValidator implements ConstraintValidator<ValidTimezone, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        // Only region IDs ("Europe/London"); fixed offsets like "+05:30" don't follow DST rules.
        return value == null || ZoneId.getAvailableZoneIds().contains(value);
    }
}
