package com.neuronix.job;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/** The jobs table. Uses only the database clock, so servers with different clocks agree. */
@Repository
@RequiredArgsConstructor
class JobStore {

    private static final int MAX_ERROR_LENGTH = 500;

    private final JdbcTemplate jdbc;

    void add(JobType type, long subjectId, String correlationId) {
        jdbc.update("INSERT INTO jobs (type, subject_id, correlation_id) VALUES (?, ?, ?)",
                type.name(), subjectId, correlationId);
    }

    /** Takes the oldest job that is due. SKIP LOCKED lets several workers do this at once without waiting. */
    Optional<Job> claim(Duration lease) {
        return jdbc.query("""
                UPDATE jobs SET status = 'RUNNING', attempts = attempts + 1, lease_token = ?,
                                leased_until = now() + ? * interval '1 millisecond'
                WHERE id = (SELECT id FROM jobs
                            WHERE status = 'PENDING' AND run_at <= now()
                               OR status = 'RUNNING' AND leased_until < now()
                            ORDER BY run_at, id
                            LIMIT 1
                            FOR UPDATE SKIP LOCKED)
                RETURNING id, type, subject_id, attempts, lease_token, correlation_id
                """, (row, number) -> new Job(
                row.getLong("id"),
                JobType.valueOf(row.getString("type")),
                row.getLong("subject_id"),
                row.getInt("attempts"),
                row.getObject("lease_token", UUID.class),
                row.getString("correlation_id")), UUID.randomUUID(), lease.toMillis()).stream().findFirst();
    }

    void renew(Job job, Duration lease) {
        jdbc.update("UPDATE jobs SET leased_until = now() + ? * interval '1 millisecond' "
                + "WHERE id = ? AND lease_token = ?", lease.toMillis(), job.id(), job.leaseToken());
    }

    void finish(Job job) {
        jdbc.update("DELETE FROM jobs WHERE id = ? AND lease_token = ?", job.id(), job.leaseToken());
    }

    void retryLater(Job job, Duration delay, String error) {
        jdbc.update("""
                UPDATE jobs SET status = 'PENDING', run_at = now() + ? * interval '1 millisecond', last_error = ?,
                                lease_token = NULL, leased_until = NULL
                WHERE id = ? AND lease_token = ?
                """, delay.toMillis(), shorten(error), job.id(), job.leaseToken());
    }

    /** Returns false if another server has taken over the job. */
    boolean markDead(Job job, String error) {
        return jdbc.update("""
                UPDATE jobs SET status = 'DEAD', last_error = ?, lease_token = NULL, leased_until = NULL
                WHERE id = ? AND lease_token = ?
                """, shorten(error), job.id(), job.leaseToken()) == 1;
    }

    /** How long until a retry is due or a lease runs out. Empty when there is nothing to wait for. */
    Optional<Duration> timeUntilNext() {
        return Optional.ofNullable(jdbc.queryForObject("""
                SELECT (extract(epoch FROM min(CASE status WHEN 'PENDING' THEN run_at ELSE leased_until END) - now())
                        * 1000)::bigint
                FROM jobs WHERE status <> 'DEAD'
                """, Long.class)).map(Duration::ofMillis);
    }

    private static String shorten(String error) {
        return error.length() > MAX_ERROR_LENGTH ? error.substring(0, MAX_ERROR_LENGTH) : error;
    }
}
