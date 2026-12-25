package com.neuronix.auth.dto;

public record ResetTokenResponse(String resetToken, long expiresInSeconds) {
}
