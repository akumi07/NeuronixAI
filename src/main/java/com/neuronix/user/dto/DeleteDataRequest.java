package com.neuronix.user.dto;

import jakarta.validation.constraints.NotBlank;

public record DeleteDataRequest(
        @NotBlank(message = "Password is required")
        String password
) {
}
