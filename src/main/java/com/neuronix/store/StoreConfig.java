package com.neuronix.store;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Redis is optional, so it is set up here and not with Spring Boot's starter, which needs an address and reports the
 * app as unhealthy when Redis is down.
 */
@Configuration
class StoreConfig {

    private static final Logger log = LoggerFactory.getLogger(StoreConfig.class);

    @Bean
    ExpiringStore expiringStore(@Value("${app.redis.url}") String url) {
        if (url.isBlank()) {
            log.info("REDIS_URL is not set: rate limits and signed-out tokens are kept in memory");
            return new InMemoryStore();
        }
        return RedisStore.connect(url);
    }
}
