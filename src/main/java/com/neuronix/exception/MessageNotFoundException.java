package com.neuronix.exception;

import org.springframework.http.HttpStatus;

public class MessageNotFoundException extends ApiException {

    public MessageNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "MESSAGE_NOT_FOUND", message);
    }
}
