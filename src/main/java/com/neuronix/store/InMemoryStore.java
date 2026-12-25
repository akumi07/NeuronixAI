package com.neuronix.store;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** For one server. Everything is lost on a restart. */
public class InMemoryStore implements ExpiringStore {

    private static final int CLEANUP_SIZE = 10_000;

    private record Entry(long value, Instant expiresAt) {

        boolean isExpired(Instant now) {
            return !expiresAt.isAfter(now);
        }
    }

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    @Override
    public Counter increment(String key, Duration window) {
        Instant now = cleanUp();
        Entry entry = entries.compute(key, (ignored, current) -> current == null || current.isExpired(now)
                ? new Entry(1, now.plus(window))
                : new Entry(current.value() + 1, current.expiresAt()));
        return new Counter(entry.value(), Duration.between(now, entry.expiresAt()));
    }

    @Override
    public void put(String key, Duration timeToLive) {
        entries.put(key, new Entry(1, cleanUp().plus(timeToLive)));
    }

    @Override
    public boolean contains(String key) {
        Entry entry = entries.get(key);
        return entry != null && !entry.isExpired(Instant.now());
    }

    @Override
    public void delete(String key) {
        entries.remove(key);
    }

    private Instant cleanUp() {
        Instant now = Instant.now();
        if (entries.size() > CLEANUP_SIZE) {
            entries.values().removeIf(entry -> entry.isExpired(now));
        }
        return now;
    }
}
