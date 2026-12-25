package com.neuronix.ratelimit;

import com.neuronix.exception.TooManyRequestsException;
import com.neuronix.store.ExpiringStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Counts requests per key in fixed time windows. */
@Component
@RequiredArgsConstructor
public class RateLimiter {

    private final ExpiringStore store;

    public void check(String key, int limit, Duration window) {
        ExpiringStore.Counter counter = store.increment(storeKey(key), window);
        if (counter.value() > limit) {
            throw new TooManyRequestsException("RATE_LIMITED", "Too many requests. Try again later", counter.endsIn());
        }
    }

    public void reset(String key) {
        store.delete(storeKey(key));
    }

    private static String storeKey(String key) {
        return "limit:" + key;
    }
}
