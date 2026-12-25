package com.neuronix.exception;

import org.springframework.http.HttpStatus;

/** The request is fine, but not in the current state. */
public class ConflictException extends ApiException {

    public ConflictException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }
}
