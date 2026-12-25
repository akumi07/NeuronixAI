package com.neuronix.auth.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Either an access token, or PENDING_VERIFICATION when the email address has to be confirmed first. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RegisterResponse(
        String accessToken,
        String status,
        String maskedEmail,
        Long expiresInSeconds,
        Long resendAvailableInSeconds
) {
    public static RegisterResponse signedIn(String accessToken) {
        return new RegisterResponse(accessToken, null, null, null, null);
    }

    public static RegisterResponse pending(OtpSentResponse otp) {
        return new RegisterResponse(null, "PENDING_VERIFICATION", otp.maskedEmail(),
                otp.expiresInSeconds(), otp.resendAvailableInSeconds());
    }
}
