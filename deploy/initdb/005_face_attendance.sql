-- Face attendance tables. Apply before starting a backend that contains the
-- face attendance entities: production runs with schema validation, so startup
-- fails without them even while the feature is switched off.
-- encrypted_template holds an AES-256-GCM sealed face vector, never a photo.
CREATE TABLE IF NOT EXISTS face_enrollments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT NOT NULL,
    encrypted_template LONGBLOB NOT NULL,
    model_sha256 VARCHAR(64) NOT NULL,
    policy_version VARCHAR(80) NOT NULL,
    enrolled_at DATETIME(6) NOT NULL,
    approved_by VARCHAR(80) NULL,
    approved_at DATETIME(6) NULL,
    revision BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_face_enrollments_employee (employee_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS face_punch_challenges (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT NOT NULL,
    action ENUM ('PUNCH_IN','PUNCH_OUT') NOT NULL,
    token_digest VARCHAR(64) NOT NULL,
    issued_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    consumed_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_face_challenges_digest (token_digest),
    KEY ix_face_challenges_employee_action (employee_id, action),
    KEY ix_face_challenges_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
