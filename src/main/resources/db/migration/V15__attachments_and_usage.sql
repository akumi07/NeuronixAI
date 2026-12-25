-- What the user has attached to a chat. The documents themselves are stored once.
CREATE TABLE conversation_documents (
    conversation_id BIGINT NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    document_id BIGINT NOT NULL REFERENCES documents (id) ON DELETE CASCADE,
    PRIMARY KEY (conversation_id, document_id)
);
CREATE INDEX idx_conversation_documents_document ON conversation_documents (document_id);

CREATE TABLE conversation_knowledge_bases (
    conversation_id BIGINT NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    knowledge_base_id BIGINT NOT NULL REFERENCES knowledge_bases (id) ON DELETE CASCADE,
    PRIMARY KEY (conversation_id, knowledge_base_id)
);
CREATE INDEX idx_conversation_knowledge_bases_base ON conversation_knowledge_bases (knowledge_base_id);

-- One row per answer, for the daily limit and the usage page.
CREATE TABLE usage_events (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    agent VARCHAR(20),
    input_tokens BIGINT NOT NULL,
    output_tokens BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_usage_events_user ON usage_events (user_id, created_at);
