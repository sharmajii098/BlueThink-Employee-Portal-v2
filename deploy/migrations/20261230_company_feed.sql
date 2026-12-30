-- Company Feed tables. Apply before starting a backend that contains the Company Feed:
-- production validates the schema at startup. Only adds new tables; nothing existing changes.
CREATE TABLE IF NOT EXISTS feed_posts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    author_user_id VARCHAR(120) NULL,
    kind VARCHAR(20) NOT NULL,
    body VARCHAR(4000) NOT NULL,
    shared_post_id BIGINT NULL,
    poll_closes_at DATETIME(6) NULL,
    celebration_type VARCHAR(30) NULL,
    celebration_user_id VARCHAR(120) NULL,
    celebration_name VARCHAR(160) NULL,
    celebration_detail VARCHAR(240) NULL,
    celebration_years INTEGER NULL,
    celebration_key VARCHAR(160) NULL,
    hidden BIT NOT NULL DEFAULT b'0',
    hidden_by VARCHAR(120) NULL,
    hidden_reason VARCHAR(300) NULL,
    hidden_at DATETIME(6) NULL,
    deleted_at DATETIME(6) NULL,
    deleted_by VARCHAR(120) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_feed_post_celebration (celebration_key),
    KEY idx_feed_post_visible (deleted_at, hidden, id),
    KEY idx_feed_post_author (author_user_id, created_at),
    KEY idx_feed_post_shared (shared_post_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS feed_media (
    id BIGINT NOT NULL AUTO_INCREMENT,
    post_id BIGINT NULL,
    uploaded_by VARCHAR(120) NOT NULL,
    kind VARCHAR(10) NOT NULL,
    content_type VARCHAR(60) NOT NULL,
    size_bytes BIGINT NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    storage_name VARCHAR(80) NOT NULL,
    poster_storage_name VARCHAR(80) NULL,
    duration_seconds INTEGER NULL,
    sort_order INTEGER NOT NULL,
    scan_status VARCHAR(20) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_feed_media_storage (storage_name),
    KEY idx_feed_media_post (post_id, sort_order),
    KEY idx_feed_media_unattached (uploaded_by, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS feed_likes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    post_id BIGINT NOT NULL,
    user_id VARCHAR(120) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_feed_like_post_user (post_id, user_id),
    KEY idx_feed_like_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS feed_comments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    post_id BIGINT NOT NULL,
    author_user_id VARCHAR(120) NOT NULL,
    body VARCHAR(1000) NOT NULL,
    deleted BIT NOT NULL DEFAULT b'0',
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_feed_comment_post (post_id, id),
    KEY idx_feed_comment_author (author_user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS feed_poll_options (
    id BIGINT NOT NULL AUTO_INCREMENT,
    post_id BIGINT NOT NULL,
    label VARCHAR(80) NOT NULL,
    sort_order INTEGER NOT NULL,
    PRIMARY KEY (id),
    KEY idx_feed_poll_option_post (post_id, sort_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS feed_poll_votes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    post_id BIGINT NOT NULL,
    option_id BIGINT NOT NULL,
    user_id VARCHAR(120) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_feed_vote_post_user (post_id, user_id),
    KEY idx_feed_vote_option (option_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS feed_reports (
    id BIGINT NOT NULL AUTO_INCREMENT,
    post_id BIGINT NOT NULL,
    reporter_user_id VARCHAR(120) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL,
    resolved_by VARCHAR(120) NULL,
    resolution VARCHAR(20) NULL,
    resolved_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_feed_report_post_user (post_id, reporter_user_id),
    KEY idx_feed_report_status (status, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
