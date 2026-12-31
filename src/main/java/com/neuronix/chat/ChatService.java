package com.neuronix.chat;

import com.neuronix.agent.AgentRunner;
import com.neuronix.agent.AiServiceProperties;
import com.neuronix.agent.TurnEvent;
import com.neuronix.agent.TurnStoppedException;
import com.neuronix.chat.dto.ChatRequest;
import com.neuronix.chat.dto.ChatResponse;
import com.neuronix.exception.ApiException;
import com.neuronix.exception.ErrorResponse;
import com.neuronix.security.CurrentUserService;
import com.neuronix.user.User;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

/** Answers messages with the agents, in one piece or as a stream. */
@Service
@RequiredArgsConstructor
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    private static final String STREAM_PATH = "/api/v1/chat/stream";
    private static final long KEEP_ALIVE_SECONDS = 15;
    private static final long SHUTDOWN_SECONDS = 5;

    private final AgentRunner agents;
    private final TurnStore store;
    private final RunningTurns runningTurns;
    private final CurrentUserService currentUserService;
    private final AiServiceProperties aiService;
    private final MeterRegistry metrics;
    private final ExecutorService turnThreads =
            Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("turn-", 0).factory());
    private final ScheduledExecutorService keepAlive =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("chat-sse").daemon().factory());

    record Started(Long conversationId, Long questionId, Long answerId) {
    }

    public ChatResponse chat(ChatRequest request) {
        User user = currentUserService.getCurrentUser();
        RunningTurns.Running running = runningTurns.begin(user.getId());
        try {
            Turn turn = store.start(user, request);
            runningTurns.belongsTo(running, turn.conversationId());
            return answer(turn, running, event -> { });
        } finally {
            runningTurns.end(running);
        }
    }

    /**
     * Problems with the request are normal error answers. Later ones arrive as an "error" event. If the browser goes
     * away, the task still finishes and the user gets a notification.
     */
    public SseEmitter stream(ChatRequest request) {
        return stream(user -> store.start(user, request));
    }

    public SseEmitter continueAnswer(Long conversationId) {
        return stream(user -> store.continueAnswer(user, conversationId));
    }

    private SseEmitter stream(Function<User, Turn> start) {
        User user = currentUserService.getCurrentUser();
        RunningTurns.Running running = runningTurns.begin(user.getId());
        try {
            Turn turn = start.apply(user);
            runningTurns.belongsTo(running, turn.conversationId());
            BrowserStream browser = new BrowserStream(aiService.turnTimeout().plus(Duration.ofMinutes(1)));
            Map<String, String> logContext = MDC.getCopyOfContextMap();
            turnThreads.execute(() -> {
                if (logContext != null) {
                    MDC.setContextMap(logContext);
                }
                try {
                    answer(turn, running, browser);
                } finally {
                    runningTurns.end(running);
                }
            });
            return browser.emitter();
        } catch (RuntimeException exception) {
            runningTurns.end(running);
            throw exception;
        }
    }

    private void answer(Turn turn, RunningTurns.Running running, BrowserStream browser) {
        ScheduledFuture<?> heartbeat = keepAlive.scheduleWithFixedDelay(
                browser::keepAlive, KEEP_ALIVE_SECONDS, KEEP_ALIVE_SECONDS, TimeUnit.SECONDS);
        try {
            browser.send("start", new Started(turn.conversationId(), turn.questionId(), turn.answerId()));
            ChatResponse response = answer(turn, running, event -> browser.send(nameOf(event), event));
            browser.send("done", response);
            if (browser.isGone() && response.message().status() == MessageStatus.COMPLETED) {
                store.notifyUser(turn);
            }
        } catch (ApiException exception) {
            browser.send("error", ErrorResponse.of(
                    exception.getStatus(), exception.getCode(), exception.getMessage(), STREAM_PATH));
        } catch (RuntimeException exception) {
            log.error("Unhandled error in a chat turn", exception);
            browser.send("error", ErrorResponse.generic(HttpStatus.INTERNAL_SERVER_ERROR, STREAM_PATH));
        } finally {
            heartbeat.cancel(false);
            browser.close();
        }
    }

    /** Whatever happens, the turn does not stay RUNNING. */
    private ChatResponse answer(Turn turn, RunningTurns.Running running, Consumer<TurnEvent> listener) {
        Timer.Sample time = Timer.start(metrics);
        ChatResponse response;
        try {
            response = runAndSave(turn, running, listener);
        } catch (RuntimeException exception) {
            record(time, "failed", null);
            throw exception;
        }
        record(time, response.message().status().name().toLowerCase(Locale.ROOT), response.message().agent());
        log.info("Answer {} in conversation {}: {} by {}", turn.answerId(), turn.conversationId(),
                response.message().status(), response.message().agent());
        return response;
    }

    private void record(Timer.Sample time, String outcome, Object agent) {
        time.stop(Timer.builder("neuronix.chat.turns")
                .description("Answers, as the user sees them")
                .tag("outcome", outcome)
                .tag("agent", agent == null ? "none" : agent.toString().toLowerCase(Locale.ROOT))
                .register(metrics));
    }

    private ChatResponse runAndSave(Turn turn, RunningTurns.Running running, Consumer<TurnEvent> listener) {
        TurnProgress progress = new TurnProgress(turn, listener);
        TurnEvent.Done done;
        try {
            done = agents.run(turn.request(), progress, running.control());
        } catch (TurnStoppedException exception) {
            return store.interrupt(turn, progress);
        } catch (RuntimeException exception) {
            if (!progress.isWritten()) {
                store.undo(turn, progress);
                throw exception;
            }
            log.warn("The answer stopped early: {}", exception.toString());
            return store.interrupt(turn, progress);
        }
        return store.finish(turn, done, progress);
    }

    private static String nameOf(TurnEvent event) {
        return switch (event) {
            case TurnEvent.Route route -> "route";
            case TurnEvent.Resume resume -> "resume";
            case TurnEvent.Usage usage -> "usage";
            case TurnEvent.Stage stage -> "stage";
            case TurnEvent.Tool tool -> "tool";
            case TurnEvent.Token token -> "token";
            case TurnEvent.Done done -> "done";
        };
    }

    /** Before the web server waits for open requests, so unfinished answers are saved and streams end quickly. */
    @EventListener(ContextClosedEvent.class)
    void stopAll() throws InterruptedException {
        runningTurns.stopAll();
        keepAlive.shutdownNow();
        turnThreads.shutdown();
        turnThreads.awaitTermination(SHUTDOWN_SECONDS, TimeUnit.SECONDS);
    }
}
