package com.neuronix.auth;

import com.neuronix.auth.dto.ChangePasswordRequest;
import com.neuronix.auth.dto.LoginRequest;
import com.neuronix.auth.dto.RegisterRequest;
import com.neuronix.auth.dto.ResetPasswordRequest;
import com.neuronix.auth.dto.VerifyOtpRequest;
import com.neuronix.config.AuthProperties;
import com.neuronix.exception.ApiException;
import com.neuronix.exception.BadRequestException;
import com.neuronix.exception.CurrentPasswordIncorrectException;
import com.neuronix.exception.EmailNotVerifiedException;
import com.neuronix.exception.InvalidCodeException;
import com.neuronix.exception.InvalidCredentialsException;
import com.neuronix.exception.SessionExpiredException;
import com.neuronix.otp.OtpPurpose;
import com.neuronix.otp.OtpService;
import com.neuronix.ratelimit.RateLimiter;
import com.neuronix.security.JwtService;
import com.neuronix.security.TokenRevocationService;
import com.neuronix.session.Session;
import com.neuronix.session.SessionService;
import com.neuronix.user.User;
import com.neuronix.user.UserService;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int MAX_LOGIN_FAILURES = 10;
    private static final Duration LOGIN_FAILURE_WINDOW = Duration.ofMinutes(15);

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final UserService userService;
    private final TokenRevocationService tokenRevocationService;
    private final OtpService otpService;
    private final SessionService sessionService;
    private final RateLimiter rateLimiter;
    private final AuthProperties properties;

    public Session login(LoginRequest request, String clientIp) {
        // Counted per address and client, so a stranger cannot lock someone out of their account.
        String limitKey = "login:" + clientIp + ':' + request.email();
        rateLimiter.check(limitKey, MAX_LOGIN_FAILURES, LOGIN_FAILURE_WINDOW);
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.email(), request.password()));
        } catch (BadCredentialsException exception) {
            throw new InvalidCredentialsException("Invalid email or password");
        }
        rateLimiter.reset(limitKey);
        User user = userService.findByEmail(request.email())
                .orElseThrow(() -> new InvalidCredentialsException("Invalid email or password"));
        // Checked after the password, so it tells strangers nothing.
        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException();
        }
        return sessionService.start(user);
    }

    /** Returns nothing when the email address has to be verified first; a code is then on its way. */
    @Transactional
    public Optional<Session> register(RegisterRequest request) {
        boolean verified = !properties.emailVerificationEnabled();
        User user = userService.createUser(request.email(), request.password(), verified);
        if (verified) {
            return Optional.of(sessionService.start(user));
        }
        sendOtp(request.email(), OtpPurpose.REGISTRATION);
        return Optional.empty();
    }

    @Transactional(noRollbackFor = ApiException.class)
    public Session verifyEmail(VerifyOtpRequest request) {
        otpService.verify(request.email(), OtpPurpose.REGISTRATION, request.otp());
        User user = userService.findByEmail(request.email())
                .orElseThrow(() -> new InvalidCodeException("OTP_INVALID", "That code is not right"));
        user.setEmailVerified(true);
        return sessionService.start(user);
    }

    public Session refresh(String refreshToken) {
        if (refreshToken == null) {
            throw new SessionExpiredException();
        }
        return sessionService.refresh(refreshToken);
    }

    public void sendOtp(String email, OtpPurpose purpose) {
        boolean deliver = userService.findByEmail(email)
                .map(user -> purpose == OtpPurpose.PASSWORD_RESET || !user.isEmailVerified())
                .orElse(false);
        otpService.send(email, purpose, deliver);
    }

    public String verifyPasswordResetOtp(VerifyOtpRequest request) {
        return otpService.verifyForReset(request.email(), request.otp());
    }

    @Transactional(noRollbackFor = ApiException.class)
    public void resetPassword(ResetPasswordRequest request) {
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new BadRequestException("Passwords do not match");
        }
        User user = userService.findByEmail(otpService.redeemResetToken(request.resetToken()))
                .orElseThrow(() -> new InvalidCodeException("RESET_TOKEN_INVALID", "Start the password reset again"));
        user.setEmailVerified(true); // the code proved that they own the address
        setPassword(user, request.newPassword());
    }

    @Transactional
    public void changePassword(String email, ChangePasswordRequest request) {
        User user = userService.findByEmail(email).orElseThrow(SessionExpiredException::new);
        if (!userService.hasPassword(user, request.currentPassword())) {
            throw new CurrentPasswordIncorrectException();
        }
        setPassword(user, request.newPassword());
    }

    /** Works with an expired access token too, as long as the cookie is there. */
    public void logout(String authorization, String refreshToken) {
        if (refreshToken != null) {
            sessionService.end(refreshToken);
        }
        if (authorization != null && authorization.startsWith("Bearer ")) {
            try {
                tokenRevocationService.revoke(jwtService.parse(authorization.substring(7)));
            } catch (JwtException | IllegalArgumentException exception) {
                // Already invalid, so there is nothing to revoke.
            }
        }
    }

    private void setPassword(User user, String newPassword) {
        userService.updatePassword(user, newPassword);
        sessionService.endAll(user);
    }
}
