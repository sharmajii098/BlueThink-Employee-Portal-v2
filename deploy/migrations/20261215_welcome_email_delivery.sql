-- Apply with the selected employees database; retain records across restarts and deployments.
-- Existing databases: apply reviewed migration before deploying the new backend.
CREATE TABLE IF NOT EXISTS welcome_email_delivery (
    employee_id BIGINT NOT NULL,
    delivery_state VARCHAR(16) NOT NULL,
    claim_token CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    attempt_count INT UNSIGNED NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (employee_id),
    CONSTRAINT chk_welcome_email_state CHECK (delivery_state IN ('SENDING','SENT','RETRYABLE','UNKNOWN')),
    CONSTRAINT chk_welcome_email_claim CHECK ((delivery_state='SENDING' AND claim_token IS NOT NULL) OR (delivery_state<>'SENDING' AND claim_token IS NULL))
) ENGINE=InnoDB;
