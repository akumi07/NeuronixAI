package com.neuronix.auth.dto;

import com.neuronix.validation.Password;
import jakarta.validation.constraints.NotBlank;

public record ResetPasswordRequest(
        @NotBlank(message = "Reset token is required")
        String resetToken,

        @Password
        String newPassword,

        @NotBlank(message = "Confirm the new password")
        String confirmPassword
) {
}
