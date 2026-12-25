package com.neuronix.auth;

import com.neuronix.auth.dto.AuthResponse;
import com.neuronix.auth.dto.ChangePasswordRequest;
import com.neuronix.auth.dto.ForgotPasswordRequest;
import com.neuronix.auth.dto.LoginRequest;
import com.neuronix.auth.dto.OtpSentResponse;
import com.neuronix.auth.dto.RegisterRequest;
import com.neuronix.auth.dto.RegisterResponse;
import com.neuronix.auth.dto.ResendOtpRequest;
import com.neuronix.auth.dto.ResetPasswordRequest;
import com.neuronix.auth.dto.ResetTokenResponse;
import com.neuronix.auth.dto.VerifyOtpRequest;
import com.neuronix.otp.OtpPurpose;
import com.neuronix.otp.OtpService;
import com.neuronix.session.RefreshCookie;
import com.neuronix.session.Session;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final RefreshCookie refreshCookie;

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return signedIn(authService.login(request, http.getRemoteAddr()));
    }

    @PostMapping("/register")
    public ResponseEntity<RegisterResponse> register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request)
                .map(session -> withCookie(session).body(RegisterResponse.signedIn(session.accessToken())))
                .orElseGet(() -> ResponseEntity.ok(
                        RegisterResponse.pending(OtpSentResponse.forEmail(request.email()))));
    }

    @PostMapping("/verify-email-otp")
    public ResponseEntity<AuthResponse> verifyEmail(@Valid @RequestBody VerifyOtpRequest request) {
        return signedIn(authService.verifyEmail(request));
    }

    /** Exchanges the refresh cookie for a new access token and a new cookie. */
    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            @CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken) {
        return signedIn(authService.refresh(refreshToken));
    }

    @PostMapping("/resend-otp")
    public OtpSentResponse resendOtp(@Valid @RequestBody ResendOtpRequest request) {
        authService.sendOtp(request.email(), request.purpose());
        return OtpSentResponse.forEmail(request.email());
    }

    /** Step 1 of a password reset. The answer is the same whether or not the account exists. */
    @PostMapping("/forgot-password/request")
    public OtpSentResponse requestPasswordReset(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.sendOtp(request.email(), OtpPurpose.PASSWORD_RESET);
        return OtpSentResponse.forEmail(request.email());
    }

    /** Step 2: exchanges the emailed code for a single-use reset token. */
    @PostMapping("/forgot-password/verify-otp")
    public ResetTokenResponse verifyPasswordResetOtp(@Valid @RequestBody VerifyOtpRequest request) {
        return new ResetTokenResponse(authService.verifyPasswordResetOtp(request), OtpService.VALIDITY.toSeconds());
    }

    /** Step 3: sets the new password and signs the user out everywhere. */
    @PostMapping("/forgot-password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
    }

    /** Signs the user out everywhere, including here. */
    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(
            @Valid @RequestBody ChangePasswordRequest request, Authentication authentication) {
        authService.changePassword(authentication.getName(), request);
        return signedOut();
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken) {
        authService.logout(authorization, refreshToken);
        return signedOut();
    }

    private ResponseEntity<AuthResponse> signedIn(Session session) {
        return withCookie(session).body(new AuthResponse(session.accessToken()));
    }

    private ResponseEntity.BodyBuilder withCookie(Session session) {
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, refreshCookie.holding(session.refreshToken()));
    }

    private ResponseEntity<Void> signedOut() {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, refreshCookie.cleared()).build();
    }
}
