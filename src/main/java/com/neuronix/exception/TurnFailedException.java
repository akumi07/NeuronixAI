package com.neuronix.exception;

import org.springframework.http.HttpStatus;

/** The agents could not finish an answer. Trying again can help. */
public class TurnFailedException extends ApiException {

    public TurnFailedException(String code, String message, Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, code, message);
        initCause(cause);
    }
}
