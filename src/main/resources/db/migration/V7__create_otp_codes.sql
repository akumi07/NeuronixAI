-- One row per email and purpose. Rows are also created for unknown emails, so that every response
-- (including cooldown and attempt limits) is the same whether or not an account exists.
CREATE TABLE otp_codes (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(255) NOT NULL,
    purpose VARCHAR(20) NOT NULL,
    code_hash VARCHAR(64),
    reset_token_hash VARCHAR(64) UNIQUE,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    expires_at TIMESTAMPTZ NOT NULL,
    last_sent_at TIMESTAMPTZ,
    window_started_at TIMESTAMPTZ NOT NULL,
    sent_in_window INTEGER NOT NULL DEFAULT 0,
    UNIQUE (email, purpose)
);
CREATE INDEX idx_otp_codes_expires_at ON otp_codes (expires_at);

-- Accounts that already exist count as verified.
ALTER TABLE users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT TRUE;
