package com.neuronix.chat;

import com.neuronix.agent.TurnRequest;

/**
 * A question that is being answered.
 *
 * @param newConversation the conversation was created for this question
 */
record Turn(TurnRequest request, String title, Long questionId, Long answerId, boolean newConversation) {

    Long userId() {
        return request.userId();
    }

    Long conversationId() {
        return request.conversationId();
    }
}
