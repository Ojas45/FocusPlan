package com.focusplan.common.error;

import org.springframework.http.HttpStatus;

/** 502: a service we depend on failed or gave an unusable answer. */
public class BadGatewayException extends ApiException {

    public BadGatewayException(String message) {
        super(HttpStatus.BAD_GATEWAY, message);
    }
}
