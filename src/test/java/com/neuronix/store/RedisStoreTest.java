package com.neuronix.store;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Against a real Redis. Two stores stand for two servers. */
class RedisStoreTest {

    private static final Duration MINUTE = Duration.ofMinutes(1);
    private static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379).withCommand("redis-server", "--requirepass", "secret");
    private static RedisStore one;
    private static RedisStore two;

    @BeforeAll
    static void start() {
        REDIS.start();
        String url = "redis://default:secret@" + REDIS.getHost() + ':' + REDIS.getMappedPort(6379);
        one = RedisStore.connect(url);
        two = RedisStore.connect(url);
    }

    @AfterAll
    static void stop() {
        one.close();
        two.close();
        REDIS.stop();
    }

    @Test
    void serversShareCountersAndValues() {
        assertThat(one.increment("shared", MINUTE).value()).isEqualTo(1);
        ExpiringStore.Counter second = two.increment("shared", MINUTE);
        assertThat(second.value()).isEqualTo(2);
        assertThat(second.endsIn()).isBetween(Duration.ofSeconds(50), MINUTE);

        one.put("token", MINUTE);
        assertThat(two.contains("token")).isTrue();
        assertThat(two.contains("other")).isFalse();
        two.delete("shared");
        assertThat(one.increment("shared", MINUTE).value()).isEqualTo(1);
    }

    @Test
    void valuesDisappear() {
        one.put("short", Duration.ofMillis(200));
        one.increment("counter", Duration.ofMillis(200));

        await().atMost(Duration.ofSeconds(5)).until(() -> !two.contains("short"));
        assertThat(one.increment("counter", MINUTE).value()).isEqualTo(1);
    }

    @Test
    void redisNeverSeesEmailAddresses() throws Exception {
        one.put("login:1.2.3.4:someone@example.com", MINUTE);

        String keys = REDIS.execInContainer("redis-cli", "-a", "secret", "--no-auth-warning", "keys", "*").getStdout();
        assertThat(keys.strip().lines()).isNotEmpty().allMatch(key -> key.matches("neuronix:[0-9a-f]{64}"));
    }

    @Test
    void withoutRedisTheServerUsesItsOwnMemory() {
        try (RedisStore store = RedisStore.connect("redis://localhost:1")) {
            assertThat(store.increment("a", MINUTE).value()).isEqualTo(1);
            long started = System.nanoTime();
            assertThat(store.increment("a", MINUTE).value()).isEqualTo(2);
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(200));
            store.put("token", MINUTE);
            assertThat(store.contains("token")).isTrue();
        }
    }
}
