package com.neuronix.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Base for every error we raise on purpose. The code is stable and safe for clients to branch on;
 * the message is shown to users, so it must never contain internal details.
 */
@Getter
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    protected ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
}
