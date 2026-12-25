package com.neuronix.agent;

import java.util.function.Consumer;

/** Answers messages. The ai-service does it, or a single model while the ai-service is turned off. */
public interface AgentRunner {

    /**
     * Blocks until the answer is complete.
     *
     * @param listener gets every event except the last one, which is returned
     * @param control  stops the turn from another thread
     * @throws TurnStoppedException if it was stopped
     */
    TurnEvent.Done run(TurnRequest request, Consumer<TurnEvent> listener, TurnControl control);

    /** Deletes what the agents remember about a conversation. */
    void forget(long conversationId);
}
