package com.neuronix.chat.dto;

import com.neuronix.agent.AgentName;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @param conversationId null starts a new conversation
 * @param agent          null lets NeuronixAI choose
 */
public record ChatRequest(
        Long conversationId,

        @NotBlank(message = "Message is required")
        @Size(max = 8000, message = "Message must be 8000 characters or fewer")
        String message,

        AgentName agent
) {
}
