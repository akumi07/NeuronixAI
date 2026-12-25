package com.neuronix.otp;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;

/** Reads lock the row, so parallel guesses cannot get around the attempt limit. */
interface OtpCodeRepository extends JpaRepository<OtpCode, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<OtpCode> findByEmailAndPurpose(String email, OtpPurpose purpose);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<OtpCode> findByResetTokenHash(String resetTokenHash);

    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO otp_codes (email, purpose, expires_at, window_started_at)
            VALUES (:email, :purpose, :now, :now)
            ON CONFLICT (email, purpose) DO NOTHING
            """)
    void insertIfMissing(String email, String purpose, Instant now);

    @Modifying
    @Query("delete from OtpCode o where o.expiresAt < :cutoff")
    void deleteExpiredBefore(Instant cutoff);
}
