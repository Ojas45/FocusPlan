package com.focusplan.common.error;

import org.springframework.http.HttpStatus;

/** 503: a feature this server can't provide right now (e.g. not configured). */
public class ServiceUnavailableException extends ApiException {

    public ServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, message);
    }
}
