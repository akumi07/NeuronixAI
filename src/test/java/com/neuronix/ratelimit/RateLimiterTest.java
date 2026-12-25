package com.neuronix.ratelimit;

import com.neuronix.exception.TooManyRequestsException;
import com.neuronix.store.InMemoryStore;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RateLimiterTest {

    private final RateLimiter limiter = new RateLimiter(new InMemoryStore());

    private void call(String key, Duration window) {
        limiter.check(key, 2, window);
    }

    @Test
    void blocksAfterTheLimitPerKey() {
        Duration minute = Duration.ofMinutes(1);
        call("a", minute);
        call("a", minute);

        assertThatThrownBy(() -> call("a", minute)).isInstanceOfSatisfying(TooManyRequestsException.class,
                e -> org.assertj.core.api.Assertions.assertThat(e.getRetryAfterSeconds()).isBetween(1L, 60L));
        assertThatCode(() -> call("b", minute)).doesNotThrowAnyException();

        limiter.reset("a");
        assertThatCode(() -> call("a", minute)).doesNotThrowAnyException();
    }

    @Test
    void allowsAgainInTheNextWindow() {
        call("a", Duration.ZERO);
        call("a", Duration.ZERO);
        assertThatCode(() -> call("a", Duration.ZERO)).doesNotThrowAnyException();
    }
}
