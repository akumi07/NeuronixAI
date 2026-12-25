package com.neuronix.exception;

import org.springframework.http.HttpStatus;

/** 400 and not 401: the session itself is fine. */
public class CurrentPasswordIncorrectException extends ApiException {

    public CurrentPasswordIncorrectException() {
        super(HttpStatus.BAD_REQUEST, "CURRENT_PASSWORD_INCORRECT", "Current password is incorrect");
    }
}
