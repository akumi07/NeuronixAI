package com.neuronix.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Requests per minute.
 *
 * @param auth    per IP address: sign-in, registration and one-time codes
 * @param chat    per user: messages and questions, which cost AI credit
 * @param uploads per user: uploading a file (or a batch) and processing it again
 * @param api     per user: everything together
 */
@ConfigurationProperties("app.rate-limit")
record RateLimitProperties(int auth, int chat, int uploads, int api) {
}
