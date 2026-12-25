package com.neuronix.job;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param retryDelay  wait after the first failure; each further wait is four times longer
 * @param lease       how long a job stays reserved when its server disappears. A running job renews it
 * @param safetyCheck how often to look for jobs that another server left behind. Longer lets the database sleep
 */
@ConfigurationProperties("app.jobs")
public record JobProperties(int workers, int maxAttempts, Duration retryDelay, Duration lease, Duration safetyCheck) {

    Duration delayAfter(int failedAttempts) {
        return retryDelay.multipliedBy(1L << 2 * Math.min(failedAttempts - 1, 5));
    }
}
