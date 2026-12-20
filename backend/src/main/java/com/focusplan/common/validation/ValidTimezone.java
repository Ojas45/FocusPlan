package com.focusplan.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** An IANA time-zone ID such as {@code Europe/London} or {@code Asia/Kolkata}. Null is valid. */
@Documented
@Constraint(validatedBy = TimezoneValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidTimezone {
    String message() default "must be a valid IANA time zone, e.g. Europe/London";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
