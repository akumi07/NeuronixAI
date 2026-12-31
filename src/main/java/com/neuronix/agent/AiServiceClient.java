package com.neuronix.agent;

import com.neuronix.config.CorrelationIdFilter;
import com.neuronix.config.InternalApiProperties;
import com.neuronix.exception.AiUnavailableException;
import com.neuronix.exception.TurnFailedException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Calls the Python ai-service. Keep in sync with docs/contracts/ai-service.yaml. */
@Component
@ConditionalOnProperty(name = "app.ai-service.enabled", havingValue = "true")
class AiServiceClient implements AgentRunner {

    private static final Logger log = LoggerFactory.getLogger(AiServiceClient.class);
    private static final int CONNECT_ATTEMPTS = 3;
    /** The ai-service sends its headers at once, before any agent starts. */
    private static final Duration HEADERS_TIMEOUT = Duration.ofSeconds(20);
    private static final Duration FORGET_TIMEOUT = Duration.ofSeconds(10);

    private final AiServiceProperties properties;
    private final InternalApiProperties internalApi;
    private final JsonMapper json;
    private final HttpClient http;
    private final GoogleIdentity identity;
    /** After repeated failures, requests fail at once for a while and do not wait for a service that is down. */
    private final CircuitBreaker breaker = CircuitBreaker.of("ai-service", CircuitBreakerConfig.custom()
            .slidingWindowSize(10)
            .minimumNumberOfCalls(5)
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(15))
            .permittedNumberOfCallsInHalfOpenState(2)
            .build());
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("turn-timeout").daemon().factory());

    AiServiceClient(AiServiceProperties properties, InternalApiProperties internalApi, JsonMapper json) {
        if (internalApi.token() == null || internalApi.token().isBlank()) {
            throw new IllegalArgumentException("The ai-service needs INTERNAL_TOKEN");
        }
        this.properties = properties;
        this.internalApi = internalApi;
        this.json = json;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.connectTimeout())
                .build();
        this.identity = properties.googleMetadata() == null || properties.googleMetadata().toString().isBlank()
                ? null : new GoogleIdentity(http, properties.googleMetadata(), properties.baseUrl());
    }

    @Override
    public TurnEvent.Done run(TurnRequest request, Consumer<TurnEvent> listener, TurnControl control) {
        AtomicBoolean timedOut = new AtomicBoolean();
        ScheduledFuture<?> timeout = timer.schedule(() -> {
            timedOut.set(true);
            control.stop();
        }, properties.turnTimeout().toMillis(), TimeUnit.MILLISECONDS);
        try (InputStream body = open(request, control)) {
            control.onStop(() -> closeQuietly(body));
            return read(body, listener);
        } catch (IOException exception) {
            if (timedOut.get()) {
                throw new TurnFailedException("TURN_TIMEOUT", "The answer took too long", exception);
            }
            if (control.isStopped()) {
                throw new TurnStoppedException();
            }
            log.warn("The connection to the ai-service broke: {}", exception.toString());
            throw new AiUnavailableException(exception);
        } finally {
            timeout.cancel(false);
        }
    }

    @Override
    public void forget(long conversationId) {
        try {
            HttpRequest request = request("/internal/v1/chat/threads/" + conversationId)
                    .timeout(FORGET_TIMEOUT).DELETE().build();
            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status != 204) {
                throw new IOException("HTTP " + status);
            }
        } catch (IOException exception) {
            throw new AiUnavailableException(exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AiUnavailableException(exception);
        }
    }

    /** Tries again only until the ai-service has accepted the turn, so no turn runs twice. */
    private InputStream open(TurnRequest turn, TurnControl control) throws IOException {
        String body = json.writeValueAsString(turn);
        for (int attempt = 1; ; attempt++) {
            try {
                return connect(request("/internal/v1/chat/stream")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(), control);
            } catch (IOException exception) {
                if (control.isStopped()) {
                    throw new TurnStoppedException();
                }
                log.warn("The ai-service did not accept the turn, attempt {}: {}", attempt, exception.toString());
                if (attempt == CONNECT_ATTEMPTS) {
                    throw new AiUnavailableException(exception);
                }
                pause(properties.retryDelay().multipliedBy(attempt));
            }
        }
    }

    private InputStream connect(HttpRequest request, TurnControl control) throws IOException {
        try {
            breaker.acquirePermission();
        } catch (CallNotPermittedException exception) {
            throw new AiUnavailableException(exception);
        }
        long started = System.nanoTime();
        CompletableFuture<HttpResponse<InputStream>> call =
                http.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
        control.onStop(() -> call.cancel(true));
        try {
            HttpResponse<InputStream> response = call.get(HEADERS_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            if (response.statusCode() == 200) {
                breaker.onSuccess(System.nanoTime() - started, TimeUnit.NANOSECONDS);
                return response.body();
            }
            response.body().close();
            throw failed(started, new IOException("HTTP " + response.statusCode()));
        } catch (CancellationException exception) {
            breaker.releasePermission();
            throw new TurnStoppedException();
        } catch (ExecutionException exception) {
            throw failed(started, new IOException(exception.getCause()));
        } catch (TimeoutException exception) {
            call.cancel(true);
            throw failed(started, new IOException(exception));
        } catch (InterruptedException exception) {
            call.cancel(true);
            breaker.releasePermission();
            Thread.currentThread().interrupt();
            throw new TurnStoppedException();
        }
    }

    private IOException failed(long started, IOException exception) {
        breaker.onError(System.nanoTime() - started, TimeUnit.NANOSECONDS, exception);
        return exception;
    }

    /** Reads Server-Sent Events. The ai-service writes each event as one "event" and one "data" line. */
    private TurnEvent.Done read(InputStream body, Consumer<TurnEvent> listener) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8));
        String name = "";
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.startsWith("event: ")) {
                name = line.substring("event: ".length());
            } else if (line.startsWith("data: ")) {
                String data = line.substring("data: ".length());
                switch (name) {
                    case "route" -> listener.accept(parse(data, TurnEvent.Route.class));
                    case "resume" -> listener.accept(parse(data, TurnEvent.Resume.class));
                    case "usage" -> listener.accept(parse(data, TurnEvent.Usage.class));
                    case "stage" -> listener.accept(parse(data, TurnEvent.Stage.class));
                    case "tool" -> listener.accept(parse(data, TurnEvent.Tool.class));
                    case "token" -> listener.accept(parse(data, TurnEvent.Token.class));
                    case "done" -> {
                        return parse(data, TurnEvent.Done.class);
                    }
                    case "error" -> throw toException(parse(data, TurnError.class));
                    default -> log.debug("Unknown event {}", name);
                }
            }
        }
        throw new IOException("The answer ended early");
    }

    private record TurnError(String error, String message) {
    }

    private static RuntimeException toException(TurnError error) {
        return switch (error.error()) {
            case "DOCUMENTS_UNAVAILABLE", "TURN_TIMEOUT", "TURN_LIMIT_REACHED" ->
                    new TurnFailedException(error.error(), error.message(), null);
            default -> new AiUnavailableException(null);
        };
    }

    private <T> T parse(String data, Class<T> type) throws IOException {
        try {
            return json.readValue(data, type);
        } catch (JacksonException exception) {
            throw new IOException("Unexpected answer from the ai-service", exception);
        }
    }

    private HttpRequest.Builder request(String path) throws IOException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(properties.baseUrl().resolve(path))
                .header(InternalApiProperties.HEADER, internalApi.token());
        if (identity != null) {
            builder.header("Authorization", "Bearer " + identity.token());
        }
        String correlationId = MDC.get(CorrelationIdFilter.LOG_KEY);
        return correlationId == null ? builder : builder.header(CorrelationIdFilter.HEADER, correlationId);
    }

    private static void pause(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new TurnStoppedException();
        }
    }

    private static void closeQuietly(InputStream stream) {
        try {
            stream.close();
        } catch (IOException exception) {
            log.debug("Closing failed", exception);
        }
    }

    @PreDestroy
    void close() {
        timer.shutdownNow();
        http.shutdownNow();
    }
}
