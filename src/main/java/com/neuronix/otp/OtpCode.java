package com.neuronix.otp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "otp_codes")
@Getter
@Setter
class OtpCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OtpPurpose purpose;

    @Column(length = 64)
    private String codeHash;

    @Column(length = 64, unique = true)
    private String resetTokenHash;

    private int failedAttempts;

    /** Of the code, or of the reset token once the code has been used. */
    @Column(nullable = false)
    private Instant expiresAt;

    private Instant lastSentAt;

    @Column(nullable = false)
    private Instant windowStartedAt;

    private int sentInWindow;
}
