CREATE TABLE knowledge_bases (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
CREATE UNIQUE INDEX idx_knowledge_bases_user_name ON knowledge_bases (user_id, lower(name));

-- A document can be in several knowledge bases but is stored once.
CREATE TABLE knowledge_base_documents (
    knowledge_base_id BIGINT NOT NULL REFERENCES knowledge_bases (id) ON DELETE CASCADE,
    document_id BIGINT NOT NULL REFERENCES documents (id) ON DELETE CASCADE,
    PRIMARY KEY (knowledge_base_id, document_id)
);
CREATE INDEX idx_knowledge_base_documents_document ON knowledge_base_documents (document_id);
