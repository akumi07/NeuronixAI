package com.neuronix.document.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Why processing failed, in words for the user. */
@Getter
@RequiredArgsConstructor
public enum FailureReason {
    UNREADABLE("This PDF is damaged or can't be read."),
    PASSWORD_PROTECTED("This PDF is password protected. Remove the password and upload it again."),
    NO_TEXT("This PDF contains no text. Scanned pages are not supported yet."),
    TOO_MANY_PAGES("This PDF has too many pages."),
    TOO_MUCH_TEXT("This PDF contains too much text."),
    AI_UNAVAILABLE("The AI service was not available. Try again."),
    INTERNAL("Something went wrong while processing. Try again.");

    private final String message;
}
