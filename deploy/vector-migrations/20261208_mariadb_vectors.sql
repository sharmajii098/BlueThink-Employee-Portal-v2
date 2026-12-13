CREATE TABLE IF NOT EXISTS bluethink_vectors_v3 (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    source_id VARCHAR(36) NOT NULL,
    embedding_model VARCHAR(100) NOT NULL,
    allowed_roles VARCHAR(64) NOT NULL,
    embedding VECTOR(512) NOT NULL,
    INDEX idx_bt_v3_source (source_id),
    VECTOR INDEX (embedding) DISTANCE=cosine
);

CREATE TABLE IF NOT EXISTS bluethink_vectors_v5 (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    source_id VARCHAR(36) NOT NULL,
    embedding_model VARCHAR(100) NOT NULL,
    allowed_roles VARCHAR(64) NOT NULL,
    embedding VECTOR(1024) NOT NULL,
    INDEX idx_bt_v5_source (source_id),
    VECTOR INDEX (embedding) DISTANCE=cosine
);