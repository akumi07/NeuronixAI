ALTER TABLE documents
    ADD COLUMN content_hash VARCHAR(64),
    ADD COLUMN page_count INTEGER,
    ADD COLUMN chunk_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN failure_reason VARCHAR(40),
    ADD COLUMN status_changed_at TIMESTAMPTZ NOT NULL DEFAULT now();

-- The same file is stored once per user. Documents from before this migration have no hash.
CREATE UNIQUE INDEX idx_documents_user_hash ON documents (user_id, content_hash);

-- Documents from before this migration were never fully processed. UPLOADED means "waiting for the user to start it".
UPDATE documents SET status = 'UPLOADED' WHERE status <> 'UPLOADED';

-- Old chunks have no page. They are replaced when their document is processed.
ALTER TABLE document_chunks ADD COLUMN page_number INTEGER CHECK (page_number >= 1);
