-- Apply after database backup. Rehearse in staging before changing production schema.
-- Immutable approved policy versions bind payroll input to an independently approved configuration.
CREATE TABLE IF NOT EXISTS approved_payroll_policies (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    version BIGINT,
    policy_reference VARCHAR(160) NOT NULL,
    effective_from VARCHAR(7) NOT NULL,
    effective_through VARCHAR(7),
    status VARCHAR(20) NOT NULL,
    policy_json LONGTEXT NOT NULL,
    created_by VARCHAR(80) NOT NULL,
    approved_by VARCHAR(80),
    created_at DATETIME(6),
    approved_at DATETIME(6),
    CONSTRAINT uq_approved_payroll_policy_reference UNIQUE (policy_reference)
);
