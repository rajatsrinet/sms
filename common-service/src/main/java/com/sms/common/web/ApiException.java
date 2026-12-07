package com.sms.common.web;

import org.springframework.http.HttpStatus;

/** A failure with an HTTP status and a message that is safe to show to the caller. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
