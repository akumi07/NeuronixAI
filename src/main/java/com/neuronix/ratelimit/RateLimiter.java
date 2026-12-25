package com.neuronix.ratelimit;

import com.neuronix.exception.TooManyRequestsException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Counts requests per key in fixed time windows. In memory for now; Phase 3 moves this to Redis. */
@Component
public class RateLimiter {

    private static final int CLEANUP_SIZE = 10_000;

    private record Window(int count, Instant endsAt) {
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public void check(String key, int limit, Duration length) {
        Instant now = Instant.now();
        if (windows.size() > CLEANUP_SIZE) {
            windows.values().removeIf(window -> window.endsAt().isBefore(now));
        }
        Window window = windows.compute(key, (ignored, current) ->
                current == null || !current.endsAt().isAfter(now)
                        ? new Window(1, now.plus(length))
                        : new Window(current.count() + 1, current.endsAt()));
        if (window.count() > limit) {
            throw new TooManyRequestsException("RATE_LIMITED", "Too many requests. Try again later",
                    Duration.between(now, window.endsAt()));
        }
    }

    public void reset(String key) {
        windows.remove(key);
    }
}
