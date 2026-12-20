package com.focusplan.common.error;

import java.time.Duration;
import org.springframework.http.HttpStatus;

/** 429 with a {@code Retry-After} header telling the client how long to wait. */
public class TooManyRequestsException extends ApiException {

    private final Duration retryAfter;

    public TooManyRequestsException(String message, Duration retryAfter) {
        super(HttpStatus.TOO_MANY_REQUESTS, message);
        this.retryAfter = retryAfter;
    }

    public Duration getRetryAfter() {
        return retryAfter;
    }
}
