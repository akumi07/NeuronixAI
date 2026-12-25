package com.neuronix.otp;

import com.neuronix.exception.ApiException;
import com.neuronix.exception.InvalidCodeException;
import com.neuronix.exception.TooManyRequestsException;
import com.neuronix.security.SecretHasher;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * Six-digit email codes: hashed, single use, valid for 10 minutes, 5 guesses each, at most 5 codes an hour.
 */
@Service
@RequiredArgsConstructor
@Transactional(noRollbackFor = ApiException.class) // a failed guess must still be counted
public class OtpService {

    public static final Duration VALIDITY = Duration.ofMinutes(10);
    public static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);
    static final int MAX_ATTEMPTS = 5;
    static final int MAX_CODES_PER_WINDOW = 5;
    private static final Duration WINDOW = Duration.ofHours(1);
    private static final String RESET_TOKEN = "reset-token";

    private final OtpCodeRepository codes;
    private final SecretHasher hasher;
    private final ApplicationEventPublisher events;

    /**
     * @param deliver false when no account should get this code. Everything else happens as usual, so the
     *                caller cannot tell the difference.
     */
    public void send(String email, OtpPurpose purpose, boolean deliver) {
        Instant now = Instant.now();
        codes.deleteExpiredBefore(now.minus(Duration.ofDays(1)));
        codes.insertIfMissing(email, purpose.name(), now);
        OtpCode otp = codes.findByEmailAndPurpose(email, purpose).orElseThrow();
        checkSendLimits(otp, now);

        String code = hasher.newSixDigitCode();
        otp.setCodeHash(hasher.hash(context(email, purpose), code));
        otp.setResetTokenHash(null);
        otp.setFailedAttempts(0);
        otp.setExpiresAt(now.plus(VALIDITY));
        otp.setLastSentAt(now);
        otp.setSentInWindow(otp.getSentInWindow() + 1);
        if (deliver) {
            events.publishEvent(new OtpIssued(email, purpose, code));
        }
    }

    /** Uses up the code, or throws. */
    public void verify(String email, OtpPurpose purpose, String code) {
        consume(email, purpose, code);
    }

    /** Uses up a password reset code and returns a single-use token that allows one password change. */
    public String verifyForReset(String email, String code) {
        OtpCode otp = consume(email, OtpPurpose.PASSWORD_RESET, code);
        String token = hasher.newToken();
        otp.setResetTokenHash(hasher.hash(RESET_TOKEN, token));
        otp.setExpiresAt(Instant.now().plus(VALIDITY));
        return token;
    }

    /** Uses up the reset token and returns the email address it was issued for. */
    public String redeemResetToken(String token) {
        OtpCode otp = codes.findByResetTokenHash(hasher.hash(RESET_TOKEN, token))
                .orElseThrow(() -> new InvalidCodeException("RESET_TOKEN_INVALID", "Start the password reset again"));
        otp.setResetTokenHash(null);
        if (otp.getExpiresAt().isBefore(Instant.now())) {
            throw new InvalidCodeException("RESET_TOKEN_EXPIRED", "Start the password reset again");
        }
        return otp.getEmail();
    }

    private OtpCode consume(String email, OtpPurpose purpose, String code) {
        OtpCode otp = codes.findByEmailAndPurpose(email, purpose)
                .filter(candidate -> candidate.getCodeHash() != null)
                .orElseThrow(OtpService::invalidCode);
        if (otp.getExpiresAt().isBefore(Instant.now())) {
            throw new InvalidCodeException("OTP_EXPIRED", "That code has expired. Request a new one");
        }
        if (otp.getFailedAttempts() >= MAX_ATTEMPTS) {
            throw attemptsExceeded(otp);
        }
        if (!hasher.matches(context(email, purpose), code, otp.getCodeHash())) {
            otp.setFailedAttempts(otp.getFailedAttempts() + 1);
            throw otp.getFailedAttempts() >= MAX_ATTEMPTS ? attemptsExceeded(otp) : invalidCode();
        }
        otp.setCodeHash(null);
        return otp;
    }

    private static void checkSendLimits(OtpCode otp, Instant now) {
        if (otp.getWindowStartedAt().plus(WINDOW).isBefore(now)) {
            otp.setWindowStartedAt(now);
            otp.setSentInWindow(0);
        }
        Instant allowedAt = otp.getSentInWindow() >= MAX_CODES_PER_WINDOW
                ? otp.getWindowStartedAt().plus(WINDOW)
                : otp.getLastSentAt() == null ? now : otp.getLastSentAt().plus(RESEND_COOLDOWN);
        if (allowedAt.isAfter(now)) {
            throw new TooManyRequestsException("OTP_RESEND_TOO_SOON",
                    "Wait a little before requesting another code", Duration.between(now, allowedAt));
        }
    }

    private static TooManyRequestsException attemptsExceeded(OtpCode otp) {
        Duration untilResend = Duration.between(Instant.now(), otp.getLastSentAt().plus(RESEND_COOLDOWN));
        return new TooManyRequestsException("OTP_ATTEMPTS_EXCEEDED",
                "Too many incorrect codes. Request a new one", untilResend);
    }

    private static InvalidCodeException invalidCode() {
        return new InvalidCodeException("OTP_INVALID", "That code is not right");
    }

    private static String context(String email, OtpPurpose purpose) {
        return "otp:" + purpose + ':' + email;
    }
}
