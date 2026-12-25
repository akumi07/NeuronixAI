package com.neuronix.chat.dto;

/** @param response the text of the answer, also in message.content */
public record ChatResponse(
        Long conversationId,
        String response,
        MessageResponse message
) {
}
