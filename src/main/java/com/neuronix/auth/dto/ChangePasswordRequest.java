package com.neuronix.auth.dto;

import com.neuronix.validation.Password;
import jakarta.validation.constraints.NotBlank;

public record ChangePasswordRequest(
        @NotBlank(message = "Current password is required")
        String currentPassword,

        @Password
        String newPassword
) {
}
