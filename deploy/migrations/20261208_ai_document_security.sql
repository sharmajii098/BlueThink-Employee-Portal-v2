-- Apply only to a verified backed-up MySQL test database first.
-- Legacy documents remain stored but are not externally approved.
ALTER TABLE ai_knowledge_chunks
    ADD COLUMN classification VARCHAR(32)
        NOT NULL DEFAULT 'UNCLASSIFIED',
    ADD COLUMN external_processing_approved BIT
        NOT NULL DEFAULT b'0';