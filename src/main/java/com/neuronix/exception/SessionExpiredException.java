package com.neuronix.exception;

import org.springframework.http.HttpStatus;

public class SessionExpiredException extends ApiException {

    public SessionExpiredException() {
        super(HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED", "Please sign in again");
    }
}
