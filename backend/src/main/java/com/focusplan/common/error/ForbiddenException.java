package com.focusplan.common.error;

import org.springframework.http.HttpStatus;

/**
 * 403 for an action the caller can see but may not take (e.g. a room member who isn't the owner).
 * For other people's data use {@link ResourceNotFoundException} instead, so nothing leaks.
 */
public class ForbiddenException extends ApiException {

    public ForbiddenException(String message) {
        super(HttpStatus.FORBIDDEN, message);
    }
}
