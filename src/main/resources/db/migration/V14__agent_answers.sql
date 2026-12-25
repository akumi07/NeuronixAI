-- An answer is saved as RUNNING when the turn starts, so it is not lost if the server stops.
ALTER TABLE messages ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'COMPLETED'
    CHECK (status IN ('RUNNING', 'COMPLETED', 'INTERRUPTED'));
ALTER TABLE messages ADD COLUMN agent VARCHAR(20);
ALTER TABLE messages ADD COLUMN route_reason VARCHAR(500);
-- Citations, web sources and finished stages, as the API returns them.
ALTER TABLE messages ADD COLUMN details JSONB;
CREATE INDEX idx_messages_conversation ON messages (conversation_id, id DESC);
