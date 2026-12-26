package com.neuronix.agent;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

/** Proves to Cloud Run who is calling, so that the ai-service can refuse everyone else. */
class GoogleIdentity {

    /** Google's tokens last an hour. */
    private static final Duration KEEP = Duration.ofMinutes(50);

    private final HttpClient http;
    private final HttpRequest request;
    private String token;
    private Instant renewAt = Instant.MIN;

    GoogleIdentity(HttpClient http, URI metadata, URI audience) {
        this.http = http;
        this.request = HttpRequest.newBuilder(metadata.resolve(
                        "/computeMetadata/v1/instance/service-accounts/default/identity?audience="
                                + URLEncoder.encode(audience.toString(), StandardCharsets.UTF_8)))
                .header("Metadata-Flavor", "Google")
                .timeout(Duration.ofSeconds(5))
                .build();
    }

    synchronized String token() throws IOException {
        if (Instant.now().isAfter(renewAt)) {
            try {
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != 200) {
                    throw new IOException("No Google identity: HTTP " + response.statusCode());
                }
                token = response.body().strip();
                renewAt = Instant.now().plus(KEEP);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IOException(exception);
            }
        }
        return token;
    }
}
