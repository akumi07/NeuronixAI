package com.neuronix.notification;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The open browser connections of this server (Server-Sent Events). They only make notifications appear at once: the
 * database has all of them, and clients read the list again whenever they connect.
 */
@Component
class NotificationStreams {

    /** Shorter than an access token lives. The client then connects again with a fresh token. */
    private static final Duration MAX_AGE = Duration.ofMinutes(10);
    /** Keeps proxies from closing a quiet connection, and finds closed ones. */
    private static final Duration HEARTBEAT = Duration.ofSeconds(25);
    private static final int MAX_PER_USER = 5;

    private final Map<Long, List<SseEmitter>> byUser = new ConcurrentHashMap<>();
    /** All sending happens on this thread, so a slow browser never holds up a request or a job. */
    private final ScheduledExecutorService sender =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("sse").daemon().factory());

    NotificationStreams(MeterRegistry metrics) {
        Gauge.builder("neuronix.notifications.connections", byUser,
                        users -> users.values().stream().mapToInt(List::size).sum())
                .description("Open browser connections for live notifications")
                .register(metrics);
        sender.scheduleWithFixedDelay(() -> byUser.forEach((userId, emitters) -> emitters.forEach(
                        emitter -> send(userId, emitter, SseEmitter.event().comment("keep-alive")))),
                HEARTBEAT.toSeconds(), HEARTBEAT.toSeconds(), TimeUnit.SECONDS);
    }

    SseEmitter open(Long userId) {
        SseEmitter emitter = new SseEmitter(MAX_AGE.toMillis());
        List<SseEmitter> emitters = byUser.compute(userId, (id, current) -> {
            List<SseEmitter> list = current == null ? new CopyOnWriteArrayList<>() : current;
            list.add(emitter);
            return list;
        });
        emitter.onCompletion(() -> remove(userId, emitter));
        emitter.onTimeout(emitter::complete);
        emitter.onError(error -> remove(userId, emitter));
        if (emitters.size() > MAX_PER_USER) {
            SseEmitter oldest = emitters.getFirst();
            remove(userId, oldest);
            oldest.complete();
        }
        sender.execute(() -> send(userId, emitter, SseEmitter.event().name("connected").data("{}")));
        return emitter;
    }

    void push(Long userId, NotificationResponse notification) {
        sender.execute(() -> byUser.getOrDefault(userId, List.of()).forEach(emitter -> send(userId, emitter,
                SseEmitter.event().name("notification").data(notification, MediaType.APPLICATION_JSON))));
    }

    int count(Long userId) {
        return byUser.getOrDefault(userId, List.of()).size();
    }

    /** Before the web server waits for open requests, so that it can stop quickly. */
    @EventListener(ContextClosedEvent.class)
    void stop() {
        sender.shutdownNow();
        byUser.values().forEach(emitters -> emitters.forEach(SseEmitter::complete));
    }

    private void send(Long userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException exception) {
            remove(userId, emitter); // the browser is gone
        }
    }

    private void remove(Long userId, SseEmitter emitter) {
        byUser.computeIfPresent(userId, (id, emitters) -> {
            emitters.remove(emitter);
            return emitters.isEmpty() ? null : emitters;
        });
    }
}
