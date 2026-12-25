package com.neuronix.usage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param tokensPerDay how many AI tokens a user may use in 24 hours */
@ConfigurationProperties("app.usage")
record UsageProperties(long tokensPerDay) {
}
