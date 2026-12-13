-- BlueThink fresh-install chat schema.
-- Intended for empty MySQL database initialization after 001_initial_schema.sql.
-- Reviewed against current chat entity mappings; fresh-install validation required.
-- Do not execute manually against an existing database.
-- Existing databases require a separately verified migration.
CREATE TABLE chat_attachments (
  id bigint NOT NULL AUTO_INCREMENT,
  conversation_id bigint NOT NULL,
  uploaded_by varchar(120) NOT NULL,
  original_name varchar(255) NOT NULL,
  storage_name varchar(80) NOT NULL,
  content_type varchar(120) NOT NULL,
  size_bytes bigint NOT NULL,
  sha256 varchar(64) NOT NULL,
  scan_status varchar(20) NOT NULL,
  created_at datetime(6) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_chat_attachment_storage_name (storage_name),
  KEY idx_chat_attachment_conversation (conversation_id),
  KEY idx_chat_attachment_scan (scan_status)
) ENGINE=InnoDB;

CREATE TABLE chat_members (
  id bigint NOT NULL AUTO_INCREMENT,
  conversation_id bigint NOT NULL,
  username varchar(120) NOT NULL,
  member_role varchar(16) NOT NULL,
  joined_at datetime(6) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_chat_member (conversation_id, username),
  KEY idx_chat_member_user (username)
) ENGINE=InnoDB;

CREATE TABLE chat_read_receipts (
  id bigint NOT NULL AUTO_INCREMENT,
  message_id bigint NOT NULL,
  username varchar(120) NOT NULL,
  read_at datetime(6) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_chat_read_message_user (message_id, username),
  KEY idx_chat_receipt_user (username)
) ENGINE=InnoDB;
