package com.neuronix.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
class NotificationStore {

    private static final String COLUMNS = "id, type, subject_id, subject_name, created_at, read_at";
    private static final RowMapper<NotificationResponse> ROW = (row, number) -> new NotificationResponse(
            row.getLong("id"),
            NotificationType.valueOf(row.getString("type")),
            row.getObject("subject_id", Long.class),
            row.getString("subject_name"),
            row.getTimestamp("created_at").toInstant(),
            row.getTimestamp("read_at") != null);

    private final JdbcTemplate jdbc;

    /** Returns nothing if the user has muted this type. */
    Optional<NotificationResponse> add(NotificationEvent event) {
        return jdbc.query("""
                INSERT INTO notifications (user_id, type, subject_id, subject_name, created_at)
                SELECT ?, ?, ?, ?, now()
                WHERE NOT EXISTS (SELECT 1 FROM muted_notifications WHERE user_id = ? AND type = ?)
                RETURNING\s""" + COLUMNS, ROW,
                event.userId(), event.type().name(), event.subjectId(), event.subjectName(),
                event.userId(), event.type().name()).stream().findFirst();
    }

    void deleteOld(Long userId) {
        jdbc.update("DELETE FROM notifications WHERE user_id = ? AND created_at < now() - interval '90 days'", userId);
    }

    /** Newest first. */
    List<NotificationResponse> find(Long userId, int limit, long offset) {
        return jdbc.query("SELECT " + COLUMNS + " FROM notifications WHERE user_id = ? ORDER BY id DESC "
                + "LIMIT ? OFFSET ?", ROW, userId, limit, offset);
    }

    int countUnread(Long userId) {
        return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND read_at IS NULL",
                Integer.class, userId);
    }

    /** @param upToId newer notifications stay unread, because the user has not seen them */
    void markRead(Long userId, long upToId) {
        jdbc.update("UPDATE notifications SET read_at = now() WHERE user_id = ? AND id <= ? AND read_at IS NULL",
                userId, upToId);
    }

    List<NotificationType> findMuted(Long userId) {
        return jdbc.queryForList("SELECT type FROM muted_notifications WHERE user_id = ?", String.class, userId)
                .stream().map(NotificationType::valueOf).toList();
    }

    void setMuted(Long userId, Collection<NotificationType> types, boolean muted) {
        String sql = muted
                ? "INSERT INTO muted_notifications (user_id, type) VALUES (?, ?) ON CONFLICT DO NOTHING"
                : "DELETE FROM muted_notifications WHERE user_id = ? AND type = ?";
        types.forEach(type -> jdbc.update(sql, userId, type.name()));
    }
}
