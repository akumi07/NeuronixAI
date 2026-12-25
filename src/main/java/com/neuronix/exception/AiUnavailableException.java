package com.neuronix.exception;

import org.springframework.http.HttpStatus;

public class AiUnavailableException extends ApiException {

    public AiUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", "The AI service is not available right now");
        initCause(cause);
    }
}
