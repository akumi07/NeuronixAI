package com.neuronix.auth.dto;

import com.neuronix.otp.OtpService;

public record OtpSentResponse(String maskedEmail, long expiresInSeconds, long resendAvailableInSeconds) {

    public static OtpSentResponse forEmail(String email) {
        return new OtpSentResponse(mask(email),
                OtpService.VALIDITY.toSeconds(), OtpService.RESEND_COOLDOWN.toSeconds());
    }

    private static String mask(String email) {
        return email.charAt(0) + "***" + email.substring(email.lastIndexOf('@'));
    }
}
