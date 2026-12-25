CREATE TABLE IF NOT EXISTS workspace_meta (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  workspace_id VARCHAR(36) NOT NULL,
  schema_version VARCHAR(64) NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_workspace_meta_id (workspace_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS job_profiles (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  workspace_id VARCHAR(36) NOT NULL,
  company_name VARCHAR(200) NULL,
  position_name VARCHAR(200) NULL,
  jd_text LONGTEXT NULL,
  extracted_profile JSON NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_job_profile_workspace (workspace_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS documents (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  workspace_id VARCHAR(36) NOT NULL,
  document_type VARCHAR(32) NOT NULL,
  file_name VARCHAR(255) NULL,
  source_url VARCHAR(1000) NULL,
  source_platform VARCHAR(40) NULL,
  content_type VARCHAR(120) NULL,
  raw_text LONGTEXT NULL,
  extracted_text LONGTEXT NULL,
  parse_status VARCHAR(24) NOT NULL DEFAULT 'COMPLETED',
  parse_error TEXT NULL,
  owner_user_id BIGINT NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  KEY idx_documents_type_created (document_type, created_at),
  KEY idx_documents_owner (owner_user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS document_chunks (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  document_id BIGINT NOT NULL,
  chunk_index INT NOT NULL,
  content MEDIUMTEXT NOT NULL,
  metadata JSON NULL,
  content_hash CHAR(64) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_document_chunk (document_id, chunk_index),
  CONSTRAINT fk_document_chunk_document FOREIGN KEY (document_id) REFERENCES documents(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS source_items (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  document_id BIGINT NOT NULL,
  source_platform VARCHAR(40) NOT NULL,
  source_url VARCHAR(1000) NULL,
  title VARCHAR(500) NULL,
  author_name VARCHAR(200) NULL,
  published_at TIMESTAMP(3) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT fk_source_document FOREIGN KEY (document_id) REFERENCES documents(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS question_sets (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  workspace_id VARCHAR(36) NOT NULL,
  name VARCHAR(200) NOT NULL,
  generation_task_id VARCHAR(36) NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
  created_by BIGINT NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS questions (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  question_set_id BIGINT NULL,
  document_id BIGINT NULL,
  title VARCHAR(1000) NOT NULL,
  question_type VARCHAR(32) NOT NULL DEFAULT 'TECHNICAL',
  difficulty VARCHAR(24) NOT NULL DEFAULT 'INTERMEDIATE',
  reference_answer MEDIUMTEXT NULL,
  follow_up_questions JSON NULL,
  source_citations JSON NULL,
  created_by BIGINT NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  KEY idx_questions_set (question_set_id, created_at),
  CONSTRAINT fk_workspace_question_set FOREIGN KEY (question_set_id) REFERENCES question_sets(id) ON DELETE CASCADE,
  CONSTRAINT fk_workspace_question_document FOREIGN KEY (document_id) REFERENCES documents(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS interviews (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  workspace_id VARCHAR(36) NOT NULL,
  user_id BIGINT NOT NULL,
  question_set_id BIGINT NULL,
  mode VARCHAR(32) NOT NULL DEFAULT 'MOCK',
  status VARCHAR(24) NOT NULL DEFAULT 'IN_PROGRESS',
  score DECIMAL(5,2) NULL,
  summary MEDIUMTEXT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  completed_at TIMESTAMP(3) NULL,
  KEY idx_workspace_interview_user (user_id, created_at),
  CONSTRAINT fk_workspace_interview_set FOREIGN KEY (question_set_id) REFERENCES question_sets(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS interview_turns (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  interview_id BIGINT NOT NULL,
  sequence_no INT NOT NULL,
  question_id BIGINT NULL,
  question_snapshot TEXT NOT NULL,
  answer_text MEDIUMTEXT NULL,
  feedback MEDIUMTEXT NULL,
  score DECIMAL(5,2) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_workspace_turn_sequence (interview_id, sequence_no),
  CONSTRAINT fk_workspace_turn_interview FOREIGN KEY (interview_id) REFERENCES interviews(id) ON DELETE CASCADE,
  CONSTRAINT fk_workspace_turn_question FOREIGN KEY (question_id) REFERENCES questions(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
