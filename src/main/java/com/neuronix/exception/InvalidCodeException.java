package com.neuronix.exception;

import org.springframework.http.HttpStatus;

/** A one-time code or reset token that is wrong, expired or already used. */
public class InvalidCodeException extends ApiException {

    public InvalidCodeException(String code, String message) {
        super(HttpStatus.BAD_REQUEST, code, message);
    }
}
