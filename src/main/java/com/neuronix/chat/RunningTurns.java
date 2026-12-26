package com.neuronix.chat;

import com.neuronix.agent.TurnControl;
import com.neuronix.exception.TooManyRequestsException;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.HashSet;
import java.util.Set;

/** The turns that this server is working on. */
@Component
class RunningTurns {

    private static final int MAX_PER_USER = 3;

    static final class Running {
        private final Long userId;
        private final TurnControl control = new TurnControl();
        private Long conversationId;

        private Running(Long userId) {
            this.userId = userId;
        }

        TurnControl control() {
            return control;
        }
    }

    private final Set<Running> running = new HashSet<>();

    RunningTurns(MeterRegistry metrics) {
        Gauge.builder("neuronix.chat.running", this, RunningTurns::count)
                .description("Answers being written now")
                .register(metrics);
    }

    private synchronized int count() {
        return running.size();
    }

    synchronized Running begin(Long userId) {
        if (running.stream().filter(turn -> turn.userId.equals(userId)).count() >= MAX_PER_USER) {
            throw new TooManyRequestsException("TOO_MANY_RUNNING_TASKS",
                    "Wait until one of your running tasks is finished", Duration.ofSeconds(10));
        }
        Running turn = new Running(userId);
        running.add(turn);
        return turn;
    }

    synchronized void belongsTo(Running turn, Long conversationId) {
        turn.conversationId = conversationId;
    }

    synchronized void end(Running turn) {
        running.remove(turn);
    }

    /** Does nothing if no turn is running there. */
    synchronized void stop(Long conversationId) {
        running.stream().filter(turn -> conversationId.equals(turn.conversationId)).forEach(t -> t.control.stop());
    }

    synchronized void stopAll() {
        running.forEach(turn -> turn.control.stop());
    }
}
