package com.neuronix.chat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChatRequest(
        Long conversationId,

        @NotBlank(message = "Message is required")
        @Size(max = 8000, message = "Message must be 8000 characters or fewer")
        String message
) {
}
