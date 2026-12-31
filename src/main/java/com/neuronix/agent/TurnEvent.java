package com.neuronix.agent;

import java.util.List;

/** What happens during a turn. See the events in docs/contracts/ai-service.yaml. */
public sealed interface TurnEvent {

    /** @param team everyone who works on it, in order; empty if one agent answers alone */
    record Route(AgentName agent, String routeReason, List<AgentName> team) implements TurnEvent {
        public Route {
            team = orEmpty(team);
        }
    }

    /**
     * Comes before the new text of an answer that is continued.
     *
     * @param keep      how many characters of the unfinished text stay
     * @param restarted the whole task starts again, so nothing stays
     */
    record Resume(int keep, boolean restarted) implements TurnEvent {
    }

    /**
     * @param status "started", "completed" or "failed"
     * @param result what is known about the step when it is over
     */
    record Stage(AgentName agent, String status, Step result) implements TurnEvent {
    }

    /**
     * The record of one agent's part in a team task. Contains no text of the user or the agents.
     *
     * @param uses       whose results it was given
     * @param startedAt  ISO 8601, only passed on
     * @param error      the kind of error, or null
     */
    record Step(String id, AgentName agent, String status, List<AgentName> uses, String startedAt, String finishedAt,
                long inputTokens, long outputTokens, String error) {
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
            List<AgentName> team,
            List<Step> steps,
            String status,
            Usage usage
    ) implements TurnEvent {
        public Done {
            team = orEmpty(team);
            steps = orEmpty(steps);
        }

        /** The answer of a single agent. */
        public static Done of(String answer, AgentName agent, String routeReason, List<Citation> citations,
                              String status, Usage usage) {
            return new Done(answer, agent, routeReason, citations, List.of(), List.of(), List.of(), List.of(),
                    status, usage);
        }

        public boolean interrupted() {
            return "interrupted".equals(status);
        }
    }

    /** @param number the [1] in the answer */
    record Citation(int number, Long documentId, int page, Long chunkId, String snippet) {
    }

    record Source(int number, String title, String url) {
    }

    /** As an event: the tokens of this turn so far, so a turn that is stopped can be counted. */
    record Usage(long inputTokens, long outputTokens) implements TurnEvent {
    }

    /** An older ai-service does not send every list. */
    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}
