package com.neuronix.chat;

import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;

/** Sends events to one browser. When the browser is gone, sending does nothing, so the task can go on without it. */
class BrowserStream {

    private final SseEmitter emitter;
    private volatile boolean gone;

    BrowserStream(Duration timeout) {
        emitter = new SseEmitter(timeout.toMillis());
        emitter.onTimeout(() -> gone = true);
        emitter.onError(error -> gone = true);
    }

    SseEmitter emitter() {
        return emitter;
    }

    void send(String name, Object data) {
        send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
    }

    /** Keeps proxies from closing a quiet connection, and finds closed ones. */
    void keepAlive() {
        send(SseEmitter.event().comment("working"));
    }

    private void send(SseEmitter.SseEventBuilder event) {
        if (gone) {
            return;
        }
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException exception) {
            gone = true;
        }
    }

    boolean isGone() {
        return gone;
    }

    void close() {
        emitter.complete();
    }
}
