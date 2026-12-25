package com.neuronix.exception;

import org.springframework.http.HttpStatus;

public class ConversationNotFoundException extends ApiException {

    public ConversationNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "CONVERSATION_NOT_FOUND", message);
    }
}
