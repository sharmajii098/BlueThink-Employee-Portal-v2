-- BlueThink AI round 1: thumbs up / down on AI answers. Only adds a table; safe to run more than once.
CREATE TABLE IF NOT EXISTS ai_answer_feedback (
  id bigint NOT NULL AUTO_INCREMENT,
  owner_id varchar(100) NOT NULL,
  entry_id bigint NOT NULL,
  rating int NOT NULL,
  note varchar(500) NULL,
  question varchar(2000) NOT NULL,
  answer_excerpt varchar(1500) NOT NULL,
  created_at datetime(6) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_feedback_owner_entry (owner_id, entry_id),
  KEY idx_ai_feedback_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
