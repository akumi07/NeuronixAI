package com.neuronix.notification;

/**
 * Publish this inside a transaction to notify a user. The notification is saved in the same transaction.
 *
 * @param subjectName what the user calls it, such as a file name
 */
public record NotificationEvent(Long userId, NotificationType type, Long subjectId, String subjectName) {
}
