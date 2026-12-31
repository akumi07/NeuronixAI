package com.neuronix.chat;

import com.neuronix.agent.TurnRequest;

/**
 * A question that is being answered.
 *
 * @param newConversation the conversation was created for this question
 * @param stopped         the answer before it was continued, or null for a new answer
 */
record Turn(TurnRequest request, String title, Long questionId, Long answerId, boolean newConversation,
            Stopped stopped) {

    /** @param unfinishedFrom where the text of the step begins that was not finished */
    record Stopped(String content, int unfinishedFrom, AnswerDetails details) {
    }

    Long userId() {
        return request.userId();
    }

    Long conversationId() {
        return request.conversationId();
    }
}
