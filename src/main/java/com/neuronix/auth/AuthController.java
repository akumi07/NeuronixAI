package com.neuronix.auth;

import com.neuronix.auth.dto.AuthResponse;
import com.neuronix.auth.dto.ForgotPasswordRequest;
import com.neuronix.auth.dto.LoginRequest;
import com.neuronix.auth.dto.NewPasswordRequest;
import com.neuronix.auth.dto.OtpSentResponse;
import com.neuronix.auth.dto.RegisterRequest;
import com.neuronix.auth.dto.RegisterResponse;
import com.neuronix.auth.dto.ResendOtpRequest;
import com.neuronix.auth.dto.ResetPasswordRequest;
import com.neuronix.auth.dto.ResetTokenResponse;
import com.neuronix.auth.dto.VerifyOtpRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/register")
    public RegisterResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/verify-email-otp")
    public AuthResponse verifyEmail(@Valid @RequestBody VerifyOtpRequest request) {
        return authService.verifyEmail(request);
    }

    @PostMapping("/resend-otp")
    public OtpSentResponse resendOtp(@Valid @RequestBody ResendOtpRequest request) {
        return authService.sendOtp(request.email(), request.purpose());
    }

    /** Step 1 of a password reset. The answer is the same whether or not the account exists. */
    @PostMapping("/forgot-password/request")
    public OtpSentResponse requestPasswordReset(@Valid @RequestBody ForgotPasswordRequest request) {
        return authService.requestPasswordReset(request.email());
    }

    /** Step 2: exchanges the emailed code for a single-use reset token. */
    @PostMapping("/forgot-password/verify-otp")
    public ResetTokenResponse verifyPasswordResetOtp(@Valid @RequestBody VerifyOtpRequest request) {
        return authService.verifyPasswordResetOtp(request);
    }

    /** Step 3: sets the new password. */
    @PostMapping("/forgot-password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
    }

    @PostMapping("/new-password")
    public void newPassword(
            @RequestHeader("Authorization") String token,
            @Valid @RequestBody NewPasswordRequest request
    ) {
        authService.newPassword(token.substring(7), request);
    }

    @PostMapping("/logout")
    public String logout(@RequestHeader("Authorization") String token) {
        return authService.logout(token.startsWith("Bearer ") ? token.substring(7) : token);
    }
}
