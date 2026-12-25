package com.neuronix.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
class NotificationService {

    private final NotificationStore store;
    private final NotificationStreams streams;

    /** Saves with the caller's transaction and shows the notification once that has succeeded. */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(NotificationEvent event) {
        store.deleteOld(event.userId());
        store.add(event).ifPresent(notification ->
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        streams.push(event.userId(), notification);
                    }
                }));
    }

    Map<NotificationType, Boolean> preferences(Long userId) {
        Map<NotificationType, Boolean> preferences = new EnumMap<>(NotificationType.class);
        List<NotificationType> muted = store.findMuted(userId);
        for (NotificationType type : NotificationType.values()) {
            preferences.put(type, !muted.contains(type));
        }
        return preferences;
    }

    /** Types that are not mentioned stay as they are. */
    @Transactional
    public Map<NotificationType, Boolean> changePreferences(Long userId, Map<NotificationType, Boolean> changes) {
        changes.forEach((type, enabled) -> store.setMuted(userId, List.of(type), !enabled));
        return preferences(userId);
    }
}
