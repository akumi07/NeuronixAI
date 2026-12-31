package com.neuronix.agent;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * One message to the agents. See ChatTurnRequest in docs/contracts/ai-service.yaml.
 *
 * @param selectedAgent null lets the ai-service choose
 * @param history       oldest first, without the new message
 * @param resume        go on with the stopped task of this conversation
 * @param partialAnswer with resume: the text of the part that was not finished, to go on from there; or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TurnRequest(
        String requestId,
        Long userId,
        Long conversationId,
        String message,
        AgentName selectedAgent,
        List<Long> documentIds,
        List<Past> history,
        boolean resume,
        String partialAnswer
) {
    /** @param role "user" or "assistant" */
    public record Past(String role, String content) {
    }
}
