-- Background work. A finished job is deleted; a job that keeps failing stays here as DEAD.
CREATE TABLE jobs (
    id BIGSERIAL PRIMARY KEY,
    type VARCHAR(50) NOT NULL,
    subject_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'RUNNING', 'DEAD')),
    attempts INTEGER NOT NULL DEFAULT 0,
    run_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    lease_token UUID,
    leased_until TIMESTAMPTZ,
    last_error VARCHAR(500),
    correlation_id VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_jobs_open ON jobs (run_at, id) WHERE status <> 'DEAD';

-- Documents that were interrupted before the queue existed.
INSERT INTO jobs (type, subject_id)
SELECT 'PROCESS_DOCUMENT', id FROM documents WHERE status IN ('QUEUED', 'PROCESSING') ORDER BY id;
