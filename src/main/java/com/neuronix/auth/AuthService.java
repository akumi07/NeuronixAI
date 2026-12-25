package com.neuronix.auth;

import com.neuronix.auth.dto.AuthResponse;
import com.neuronix.auth.dto.LoginRequest;
import com.neuronix.auth.dto.NewPasswordRequest;
import com.neuronix.auth.dto.OtpSentResponse;
import com.neuronix.auth.dto.RegisterRequest;
import com.neuronix.auth.dto.RegisterResponse;
import com.neuronix.auth.dto.ResetPasswordRequest;
import com.neuronix.auth.dto.ResetTokenResponse;
import com.neuronix.auth.dto.VerifyOtpRequest;
import com.neuronix.config.AuthProperties;
import com.neuronix.exception.ApiException;
import com.neuronix.exception.BadRequestException;
import com.neuronix.exception.EmailNotVerifiedException;
import com.neuronix.exception.InvalidCodeException;
import com.neuronix.exception.InvalidCredentialsException;
import com.neuronix.otp.OtpPurpose;
import com.neuronix.otp.OtpService;
import com.neuronix.security.JwtService;
import com.neuronix.security.TokenRevocationService;
import com.neuronix.user.User;
import com.neuronix.user.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final UserService userService;
    private final TokenRevocationService tokenRevocationService;
    private final OtpService otpService;
    private final AuthProperties properties;

    public AuthResponse login(LoginRequest request) {
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.email(), request.password()));
        } catch (BadCredentialsException exception) {
            throw new InvalidCredentialsException("Invalid email or password");
        }
        // Checked after the password, so it tells strangers nothing.
        if (!userService.findByEmail(request.email()).map(User::isEmailVerified).orElse(false)) {
            throw new EmailNotVerifiedException();
        }
        return new AuthResponse(jwtService.generateToken(request.email()));
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        if (!properties.emailVerificationEnabled()) {
            userService.createUser(request.email(), request.password(), true);
            return RegisterResponse.signedIn(jwtService.generateToken(request.email()));
        }
        userService.createUser(request.email(), request.password(), false);
        return RegisterResponse.pending(sendOtp(request.email(), OtpPurpose.REGISTRATION));
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthResponse verifyEmail(VerifyOtpRequest request) {
        otpService.verify(request.email(), OtpPurpose.REGISTRATION, request.otp());
        User user = userService.findByEmail(request.email())
                .orElseThrow(() -> new InvalidCodeException("OTP_INVALID", "That code is not right"));
        user.setEmailVerified(true);
        return new AuthResponse(jwtService.generateToken(user.getEmail()));
    }

    public OtpSentResponse requestPasswordReset(String email) {
        return sendOtp(email, OtpPurpose.PASSWORD_RESET);
    }

    public OtpSentResponse sendOtp(String email, OtpPurpose purpose) {
        boolean deliver = userService.findByEmail(email)
                .map(user -> purpose == OtpPurpose.PASSWORD_RESET || !user.isEmailVerified())
                .orElse(false);
        otpService.send(email, purpose, deliver);
        return OtpSentResponse.forEmail(email);
    }

    public ResetTokenResponse verifyPasswordResetOtp(VerifyOtpRequest request) {
        return new ResetTokenResponse(
                otpService.verifyForReset(request.email(), request.otp()), OtpService.VALIDITY.toSeconds());
    }

    @Transactional(noRollbackFor = ApiException.class)
    public void resetPassword(ResetPasswordRequest request) {
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new BadRequestException("Passwords do not match");
        }
        String email = otpService.redeemResetToken(request.resetToken());
        User user = userService.findByEmail(email)
                .orElseThrow(() -> new InvalidCodeException("RESET_TOKEN_INVALID", "Start the password reset again"));
        userService.updatePassword(email, request.newPassword());
        user.setEmailVerified(true); // the code proved that they own the address
    }

    public void newPassword(String token, NewPasswordRequest request) {
        userService.updatePassword(jwtService.extractEmail(token), request.password());
    }

    public String logout(String token) {
        tokenRevocationService.revokeToken(token);
        return "Logged out successfully";
    }
}
