package com.neuronix.agent;

import com.neuronix.config.CorrelationIdFilter;
import com.neuronix.config.InternalApiProperties;
import com.neuronix.exception.AiUnavailableException;
import com.neuronix.exception.TurnFailedException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Against a small HTTP server that plays the ai-service. */
class AiServiceClientTest {

    private static final String DONE = """
            event: done
            data: {"answer":"Hi","agent":"coding","routeReason":"You asked for code.",\
            "citations":[{"number":1,"documentId":9,"page":2,"chunkId":3,"snippet":"s"}],"sources":[],\
            "stages":["knowledge"],"threadId":"5","status":"completed","usage":{"inputTokens":7,"outputTokens":2}}

            """;
    private static final TurnRequest REQUEST = new TurnRequest("r1", 1L, 5L, "Hello", null, List.of(9L),
            List.of(new TurnRequest.Past("user", "Before")), false, null);

    private final AtomicInteger calls = new AtomicInteger();
    private final List<TurnEvent> events = new ArrayList<>();
    private final CountDownLatch finished = new CountDownLatch(1);
    private HttpServer server;
    private AiServiceClient client;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        client = client(Duration.ofSeconds(30));
    }

    @AfterEach
    void stop() {
        finished.countDown();
        client.close();
        server.stop(0);
        MDC.clear();
    }

    private URI url() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    private AiServiceClient client(Duration turnTimeout) {
        return client(turnTimeout, null);
    }

    private AiServiceClient client(Duration turnTimeout, URI googleMetadata) {
        return new AiServiceClient(
                new AiServiceProperties(true, url(), Duration.ofSeconds(2), turnTimeout, Duration.ofMillis(10),
                        googleMetadata),
                new InternalApiProperties("test-internal-token-0123456789abcdef"), JsonMapper.builder().build());
    }

    private interface Handler {
        void handle(HttpExchange exchange) throws IOException;
    }

    private void onStream(Handler handler) {
        server.createContext("/internal/v1/chat/stream", exchange -> {
            calls.incrementAndGet();
            try (exchange) {
                handler.handle(exchange);
            }
        });
    }

    private static void send(HttpExchange exchange, String text) throws IOException {
        if (exchange.getResponseCode() == -1) {
            exchange.sendResponseHeaders(200, 0);
        }
        exchange.getResponseBody().write(text.getBytes(StandardCharsets.UTF_8));
        exchange.getResponseBody().flush();
    }

    @Test
    void signsItsCallsOnGoogleCloudAndKeepsTheToken() {
        AtomicInteger tokens = new AtomicInteger();
        server.createContext("/computeMetadata/v1/instance/service-accounts/default/identity", exchange -> {
            try (exchange) {
                assertThat(exchange.getRequestHeaders().getFirst("Metadata-Flavor")).isEqualTo("Google");
                assertThat(exchange.getRequestURI().getQuery()).isEqualTo("audience=" + url());
                tokens.incrementAndGet();
                send(exchange, "signed\n");
            }
        });
        List<String> received = new ArrayList<>();
        onStream(exchange -> {
            received.add(exchange.getRequestHeaders().getFirst("Authorization"));
            send(exchange, DONE);
        });
        client.close();
        client = client(Duration.ofSeconds(30), url());

        run();
        run();

        assertThat(received).containsExactly("Bearer signed", "Bearer signed");
        assertThat(tokens).hasValue(1);
    }

    private TurnEvent.Done run() {
        return client.run(REQUEST, events::add, new TurnControl());
    }

    @Test
    void sendsTheContractAndReadsAllEvents() {
        MDC.put(CorrelationIdFilter.LOG_KEY, "abc");
        List<String> received = new ArrayList<>();
        onStream(exchange -> {
            received.add(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            received.add(exchange.getRequestHeaders().getFirst("X-Correlation-Id"));
            received.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            send(exchange, """
                    event: route
                    data: {"agent":"coding","routeReason":"You asked for code."}

                    event: usage
                    data: {"inputTokens":12,"outputTokens":0}

                    event: resume
                    data: {"keep":4,"restarted":false}

                    : working

                    event: stage
                    data: {"agent":"knowledge","status":"started"}

                    event: stage
                    data: {"agent":"knowledge","status":"failed","result":{"id":"r1-1","agent":"knowledge",\
                    "status":"failed","uses":[],"startedAt":"2026-12-31T10:00:00Z",\
                    "finishedAt":"2026-12-31T10:00:02Z","inputTokens":5,"outputTokens":1,"error":"AiUnavailable"}}

                    event: tool
                    data: {"name":"web search","status":"failed"}

                    event: something-new
                    data: {}

                    event: token
                    data: {"text":"Grüße\\n"}

                    """ + DONE);
        });

        TurnEvent.Done done = run();

        assertThat(received).containsExactly("test-internal-token-0123456789abcdef", "abc",
                "{\"requestId\":\"r1\",\"userId\":1,\"conversationId\":5,\"message\":\"Hello\",\"documentIds\":[9],"
                        + "\"history\":[{\"role\":\"user\",\"content\":\"Before\"}],\"resume\":false}");
        assertThat(events).containsExactly(
                new TurnEvent.Route(AgentName.CODING, "You asked for code.", List.of()),
                new TurnEvent.Usage(12, 0),
                new TurnEvent.Resume(4, false),
                new TurnEvent.Stage(AgentName.KNOWLEDGE, "started", null),
                new TurnEvent.Stage(AgentName.KNOWLEDGE, "failed", new TurnEvent.Step("r1-1", AgentName.KNOWLEDGE, "failed",
                        List.of(), "2026-12-31T10:00:00Z", "2026-12-31T10:00:02Z", 5, 1, "AiUnavailable")),
                new TurnEvent.Tool("web search", "failed"),
                new TurnEvent.Token("Grüße\n"));
        assertThat(done.citations()).containsExactly(new TurnEvent.Citation(1, 9L, 2, 3L, "s"));
        assertThat(done.stages()).containsExactly(AgentName.KNOWLEDGE);
        assertThat(done.usage()).isEqualTo(new TurnEvent.Usage(7, 2));
        assertThat(done.interrupted()).isFalse();
    }

    @Test
    void connectsAgainButNeverRunsATurnTwice() {
        onStream(exchange -> {
            if (calls.get() < 3) {
                exchange.sendResponseHeaders(503, -1);
            } else {
                send(exchange, "event: token\ndata: {\"text\":\"a\"}\n\n"); // then the connection ends
            }
        });

        assertThatThrownBy(this::run).isInstanceOf(AiUnavailableException.class);
        assertThat(calls).hasValue(3);
        assertThat(events).hasSize(1);
    }

    @Test
    void failsAtOnceAfterRepeatedFailures() {
        onStream(exchange -> exchange.sendResponseHeaders(500, -1));

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(this::run).isInstanceOf(AiUnavailableException.class);
        }
        assertThat(calls).hasValue(5);
    }

    @Test
    void errorsKeepTheirCode() {
        onStream(exchange -> send(exchange, calls.get() == 1
                ? "event: error\ndata: {\"error\":\"DOCUMENTS_UNAVAILABLE\",\"message\":\"No documents\"}\n\n"
                : "event: error\ndata: {\"error\":\"INTERNAL_SERVER_ERROR\",\"message\":\"x\"}\n\n"));

        assertThatThrownBy(this::run).isInstanceOf(TurnFailedException.class).hasMessage("No documents")
                .extracting("code").isEqualTo("DOCUMENTS_UNAVAILABLE");
        assertThatThrownBy(this::run).isInstanceOf(AiUnavailableException.class);
    }

    @Test
    void canBeStoppedWhileReading() throws Exception {
        TurnControl control = new TurnControl();
        onStream(exchange -> {
            send(exchange, "event: token\ndata: {\"text\":\"a\"}\n\n");
            awaitEnd();
        });

        assertThatThrownBy(() -> client.run(REQUEST, event -> Thread.startVirtualThread(control::stop), control))
                .isInstanceOf(TurnStoppedException.class);
    }

    @Test
    void canBeStoppedBeforeTheAnswerStarts() {
        TurnControl control = new TurnControl();
        onStream(exchange -> {
            Thread.startVirtualThread(control::stop);
            awaitEnd();
        });

        assertThatThrownBy(() -> client.run(REQUEST, events::add, control)).isInstanceOf(TurnStoppedException.class);
        assertThat(calls).hasValue(1);
    }

    @Test
    void endsAfterTheTimeLimit() {
        client.close();
        client = client(Duration.ofMillis(300));
        onStream(exchange -> {
            send(exchange, ": working\n\n");
            awaitEnd();
        });

        assertThatThrownBy(this::run).extracting("code").isEqualTo("TURN_TIMEOUT");
    }

    @Test
    void forgetsAConversation() {
        List<String> received = new ArrayList<>();
        server.createContext("/internal/v1/chat/threads/", exchange -> {
            received.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
            exchange.sendResponseHeaders(received.size() == 1 ? 204 : 500, -1);
            exchange.close();
        });

        client.forget(5);
        assertThat(received).containsExactly("DELETE /internal/v1/chat/threads/5");
        assertThatThrownBy(() -> client.forget(5)).isInstanceOf(AiUnavailableException.class);
    }

    private void awaitEnd() {
        try {
            finished.await(20, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
