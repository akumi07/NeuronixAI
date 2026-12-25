package com.neuronix.notification;

public enum NotificationType {
    DOCUMENT_READY,
    DOCUMENT_FAILED,
    /** Used from Phase 4, when agents run longer tasks. */
    TASK_DONE
}
