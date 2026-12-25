package com.neuronix.store;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisURI;
import io.lettuce.core.SocketOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;

/**
 * Keeps values in Redis. If Redis cannot be reached, this server continues with its own memory: limits then count per
 * server, and a token that was signed out on another server works until it expires.
 */
public class RedisStore implements ExpiringStore, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(RedisStore.class);

    /** One step, so a counter can never be left without an end. */
    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> INCREMENT = RedisScript.of("""
            local value = redis.call('INCR', KEYS[1])
            if value == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
            return {value, redis.call('PTTL', KEYS[1])}
            """, List.class);

    private static final Duration TIMEOUT = Duration.ofSeconds(1);
    /** After a failure, requests do not wait for Redis again until this time has passed. */
    private static final Duration PAUSE = Duration.ofSeconds(30);

    private final LettuceConnectionFactory connections;
    private final StringRedisTemplate redis;
    private final InMemoryStore local = new InMemoryStore();
    private volatile Instant pausedUntil = Instant.MIN;

    private RedisStore(LettuceConnectionFactory connections) {
        this.connections = connections;
        this.redis = new StringRedisTemplate(connections);
    }

    /** @param url redis://... or, with TLS, rediss://... The connection opens on first use. */
    public static RedisStore connect(String url) {
        RedisURI uri = RedisURI.create(url);
        var client = LettuceClientConfiguration.builder()
                .commandTimeout(TIMEOUT)
                .clientOptions(ClientOptions.builder()
                        .socketOptions(SocketOptions.builder().connectTimeout(TIMEOUT).build())
                        .build());
        if (uri.isSsl()) {
            client.useSsl();
        }
        LettuceConnectionFactory connections = new LettuceConnectionFactory(
                LettuceConnectionFactory.createRedisConfiguration(uri), client.build());
        connections.afterPropertiesSet();
        connections.start();
        return new RedisStore(connections);
    }

    @Override
    public void close() {
        connections.destroy();
    }

    @Override
    public Counter increment(String key, Duration window) {
        return orLocally(() -> {
            List<?> result = redis.execute(INCREMENT, List.of(name(key)), String.valueOf(window.toMillis()));
            return new Counter((Long) result.get(0), Duration.ofMillis((Long) result.get(1)));
        }, () -> local.increment(key, window));
    }

    @Override
    public void put(String key, Duration timeToLive) {
        local.put(key, timeToLive);
        orLocally(() -> {
            redis.opsForValue().set(name(key), "1", timeToLive);
            return null;
        }, () -> null);
    }

    @Override
    public boolean contains(String key) {
        return local.contains(key)
                || orLocally(() -> Boolean.TRUE.equals(redis.hasKey(name(key))), () -> false);
    }

    @Override
    public void delete(String key) {
        local.delete(key);
        orLocally(() -> redis.delete(name(key)), () -> false);
    }

    private <T> T orLocally(Supplier<T> remote, Supplier<T> fallback) {
        if (Instant.now().isBefore(pausedUntil)) {
            return fallback.get();
        }
        try {
            return remote.get();
        } catch (DataAccessException exception) {
            pausedUntil = Instant.now().plus(PAUSE);
            log.warn("Redis is not available, using local memory for {} seconds: {}",
                    PAUSE.toSeconds(), exception.getClass().getSimpleName());
            return fallback.get();
        }
    }

    /** Keys can contain email and IP addresses, so Redis only sees a hash. */
    private static String name(String key) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return "neuronix:" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
