package com.neuronix.job;

import com.neuronix.config.CorrelationIdFilter;
import jakarta.annotation.PreDestroy;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Runs jobs on background threads. It does not poll: it wakes up when a job is saved, when a retry is due, at startup
 * and once per safety check. So an idle database can go to sleep.
 */
@Component
class JobWorker {

    private static final Logger log = LoggerFactory.getLogger(JobWorker.class);
    private static final Duration MIN_WAIT = Duration.ofMillis(50);
    private static final Duration WAIT_AFTER_DATABASE_ERROR = Duration.ofSeconds(30);

    private final JobStore store;
    private final JobProperties properties;
    /** Looked up late, because consumers may themselves publish jobs. */
    private final ObjectProvider<JobConsumer> consumers;
    private final MeterRegistry metrics;
    private final ThreadPoolExecutor threads;
    private final ScheduledExecutorService timer =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("job-timer").daemon().factory());
    private ScheduledFuture<?> nextWake;
    private volatile boolean stopped;

    JobWorker(JobStore store, JobProperties properties, ObjectProvider<JobConsumer> consumers, MeterRegistry metrics) {
        this.store = store;
        this.properties = properties;
        this.consumers = consumers;
        this.metrics = metrics;
        // One run can wait in line. It starts after a current one ends, so it sees every job saved until then, and
        // further wake-ups can be dropped.
        this.threads = new ThreadPoolExecutor(properties.workers(), properties.workers(), 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(1), Thread.ofPlatform().name("job-", 1).daemon().factory(),
                new ThreadPoolExecutor.DiscardPolicy());
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        long interval = properties.safetyCheck().toMillis();
        timer.scheduleWithFixedDelay(this::wake, 0, interval, TimeUnit.MILLISECONDS);
    }

    /** Unfinished jobs stay reserved until their lease ends; then this or another server takes them. */
    @PreDestroy
    void stop() {
        stopped = true;
        timer.shutdownNow();
        threads.shutdownNow();
    }

    void wake() {
        threads.execute(this::runDueJobs);
    }

    private void runDueJobs() {
        try {
            while (!stopped) {
                Optional<Job> job = store.claim(properties.lease());
                if (job.isEmpty()) {
                    store.timeUntilNext().ifPresent(this::wakeAfter);
                    return;
                }
                wake(); // another thread can look for more work meanwhile
                run(job.get());
            }
        } catch (RuntimeException exception) {
            if (!stopped) {
                log.error("The job queue could not be read", exception);
                wakeAfter(WAIT_AFTER_DATABASE_ERROR);
            }
        }
    }

    private void run(Job job) {
        MDC.put(CorrelationIdFilter.LOG_KEY, job.correlationId());
        long renewal = properties.lease().toMillis() / 4;
        ScheduledFuture<?> heartbeat = timer.scheduleWithFixedDelay(
                () -> renewQuietly(job), renewal, renewal, TimeUnit.MILLISECONDS);
        try {
            JobConsumer consumer = consumerFor(job.type());
            if (job.attempts() > properties.maxAttempts()) {
                // It never reported a result, so it probably took the server down each time.
                giveUp(job, consumer, new IllegalStateException("The server stopped during every attempt"));
                return;
            }
            try {
                consumer.run(job.subjectId());
                store.finish(job);
                count(job, "finished");
            } catch (RuntimeException exception) {
                if (!stopped) {
                    handleFailure(job, consumer, exception);
                }
            }
        } finally {
            heartbeat.cancel(false);
            MDC.remove(CorrelationIdFilter.LOG_KEY);
        }
    }

    private void handleFailure(Job job, JobConsumer consumer, RuntimeException exception) {
        if (job.attempts() >= properties.maxAttempts()) {
            giveUp(job, consumer, exception);
            return;
        }
        Duration delay = properties.delayAfter(job.attempts());
        log.warn("{} {} failed, attempt {} of {}. Next try in {}",
                job.type(), job.subjectId(), job.attempts(), properties.maxAttempts(), delay, exception);
        store.retryLater(job, delay, describe(exception));
        count(job, "retried");
    }

    private void giveUp(Job job, JobConsumer consumer, RuntimeException exception) {
        log.error("{} {} failed for good. It stays in the jobs table as DEAD, id {}",
                job.type(), job.subjectId(), job.id(), exception);
        if (store.markDead(job, describe(exception))) {
            consumer.giveUp(job.subjectId(), exception);
            count(job, "dead");
        }
    }

    private void count(Job job, String result) {
        metrics.counter("neuronix.jobs", "type", job.type().name(), "result", result).increment();
    }

    private void renewQuietly(Job job) {
        try {
            store.renew(job, properties.lease());
        } catch (RuntimeException exception) {
            log.warn("Could not renew the lease of job {}", job.id(), exception);
        }
    }

    private synchronized void wakeAfter(Duration delay) {
        if (stopped) {
            return;
        }
        long millis = Math.max(delay.toMillis(), MIN_WAIT.toMillis());
        if (nextWake != null) {
            nextWake.cancel(false);
        }
        nextWake = timer.schedule(this::wake, millis, TimeUnit.MILLISECONDS);
    }

    private JobConsumer consumerFor(JobType type) {
        Map<JobType, JobConsumer> byType =
                consumers.stream().collect(Collectors.toMap(JobConsumer::type, Function.identity()));
        return Optional.ofNullable(byType.get(type))
                .orElseThrow(() -> new IllegalStateException("No consumer for " + type));
    }

    /** Only the type: messages can contain user data. */
    private static String describe(Exception exception) {
        Throwable cause = exception.getCause();
        return exception.getClass().getSimpleName()
                + (cause == null ? "" : ", caused by " + cause.getClass().getSimpleName());
    }
}
