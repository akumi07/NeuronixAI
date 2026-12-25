package com.neuronix.notification;

import java.time.Instant;

/** The frontend turns the type and name into a sentence. */
record NotificationResponse(
        Long id, NotificationType type, Long subjectId, String subjectName, Instant createdAt, boolean read) {
}
