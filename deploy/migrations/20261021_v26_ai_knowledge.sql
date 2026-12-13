-- Additive migration; apply before schema validation. Sources are published explicitly by Admin.
CREATE TABLE ai_knowledge_chunks (
 id VARCHAR(36) NOT NULL PRIMARY KEY, source_id VARCHAR(36) NOT NULL, title VARCHAR(160) NOT NULL, filename VARCHAR(200) NOT NULL, checksum VARCHAR(64) NOT NULL, allowed_roles VARCHAR(64) NOT NULL, department_id BIGINT NULL, published BIT NOT NULL, created_by VARCHAR(100) NOT NULL, created_at DATETIME(6) NOT NULL, chunk_index INT NOT NULL, content TEXT NOT NULL, embedding TEXT NOT NULL, embedding_model VARCHAR(100) NOT NULL, INDEX idx_knowledge_source(source_id), INDEX idx_knowledge_scope(published,department_id), CONSTRAINT fk_knowledge_department FOREIGN KEY(department_id) REFERENCES departments(id)
);
-- Revocation sets published=false. Do not drop the table to roll back an app release.
