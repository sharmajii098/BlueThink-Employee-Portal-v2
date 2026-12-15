-- Apply before starting the backend that records employee-created events.
-- InnoDB is required for atomic employee writes and outbox row locking.
CREATE TABLE IF NOT EXISTS employee_created_outbox (
    employee_id BIGINT NOT NULL,
    full_name VARCHAR(255) NULL,
    email VARCHAR(255) NULL,
    delivery_state VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempt_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    next_attempt_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    published_at TIMESTAMP(6) NULL DEFAULT NULL,
    last_failure VARCHAR(48) NULL,
    PRIMARY KEY (employee_id),
    KEY ix_employee_outbox_due (delivery_state, next_attempt_at, employee_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
