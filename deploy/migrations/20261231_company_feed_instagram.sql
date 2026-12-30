-- Company Feed, Instagram-style features: emoji reactions, comment replies and likes,
-- saved posts and 24-hour stories. Safe to run more than once. Only adds; nothing is removed.
-- Run after 20261230_company_feed.sql and before starting a backend that contains these features.

SET @add_reaction = IF((SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'feed_likes' AND column_name = 'reaction') = 0,
    'ALTER TABLE feed_likes ADD COLUMN reaction VARCHAR(16) NOT NULL DEFAULT ''LIKE''', 'SELECT 1');
PREPARE step FROM @add_reaction; EXECUTE step; DEALLOCATE PREPARE step;

SET @add_parent = IF((SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'feed_comments' AND column_name = 'parent_id') = 0,
    'ALTER TABLE feed_comments ADD COLUMN parent_id BIGINT NULL, ADD KEY idx_feed_comment_parent (parent_id)', 'SELECT 1');
PREPARE step FROM @add_parent; EXECUTE step; DEALLOCATE PREPARE step;

CREATE TABLE IF NOT EXISTS feed_comment_likes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    comment_id BIGINT NOT NULL,
    user_id VARCHAR(120) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_feed_comment_like (comment_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS feed_saves (
    id BIGINT NOT NULL AUTO_INCREMENT,
    post_id BIGINT NOT NULL,
    user_id VARCHAR(120) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_feed_save_post_user (post_id, user_id),
    KEY idx_feed_save_user (user_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS feed_stories (
    id BIGINT NOT NULL AUTO_INCREMENT,
    author_user_id VARCHAR(120) NOT NULL,
    media_id BIGINT NOT NULL,
    caption VARCHAR(200) NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_feed_story_media (media_id),
    KEY idx_feed_story_expires (expires_at),
    KEY idx_feed_story_author (author_user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS feed_story_views (
    id BIGINT NOT NULL AUTO_INCREMENT,
    story_id BIGINT NOT NULL,
    viewer_user_id VARCHAR(120) NOT NULL,
    viewed_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_feed_story_view (story_id, viewer_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
