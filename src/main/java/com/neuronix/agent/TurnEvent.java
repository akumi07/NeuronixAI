package com.neuronix.agent;

import java.util.List;

/** What happens during a turn. See the events in docs/contracts/ai-service.yaml. */
public sealed interface TurnEvent {

    record Route(AgentName agent, String routeReason) implements TurnEvent {
    }

    /** @param status "started" or "completed" */
    record Stage(AgentName agent, String status) implements TurnEvent {
    }

    /** @param status "started", "completed" or "failed" */
    record Tool(String name, String status) implements TurnEvent {
    }

    record Token(String text) implements TurnEvent {
    }

    /**
     * Always the last event.
     *
     * @param status "completed", or "interrupted" when the user can continue the task
     * @param stages the finished steps of a task that several agents worked on
     */
    record Done(
            String answer,
            AgentName agent,
            String routeReason,
            List<Citation> citations,
            List<Source> sources,
            List<AgentName> stages,
            String status,
            Usage usage
    ) implements TurnEvent {
        public boolean interrupted() {
            return "interrupted".equals(status);
        }
    }

    /** @param number the [1] in the answer */
    record Citation(int number, Long documentId, int page, Long chunkId, String snippet) {
    }

    record Source(int number, String title, String url) {
    }

    record Usage(long inputTokens, long outputTokens) {
    }
}
