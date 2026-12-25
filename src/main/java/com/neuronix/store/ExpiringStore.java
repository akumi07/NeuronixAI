package com.neuronix.store;

import java.time.Duration;

/** Small values that disappear by themselves, shared by all servers when Redis is configured. */
public interface ExpiringStore {

    /** @param endsIn time until the counter starts again at zero */
    record Counter(long value, Duration endsIn) {
    }

    /** Adds one. The first call for a key starts its window. */
    Counter increment(String key, Duration window);

    void put(String key, Duration timeToLive);

    boolean contains(String key);

    void delete(String key);
}
