-- Interview Assistant relational schema (MySQL 8.0+).
-- The script is safe to run repeatedly in a fresh or existing database.
SET NAMES utf8mb4;
SET time_zone = '+08:00';

CREATE USER IF NOT EXISTS 'canal'@'%' IDENTIFIED BY 'canal';
GRANT REPLICATION SLAVE, REPLICATION CLIENT, SELECT ON *.* TO 'canal'@'%';
FLUSH PRIVILEGES;

CREATE TABLE IF NOT EXISTS users (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  email VARCHAR(255) NULL,
  phone VARCHAR(32) NULL,
  password_hash VARCHAR(255) NOT NULL,
  role VARCHAR(32) NOT NULL DEFAULT 'USER',
  status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
  remember_me_default BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_users_email (email),
  UNIQUE KEY uk_users_phone (phone),
  KEY idx_users_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS verification_codes (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  channel VARCHAR(16) NOT NULL,
  target VARCHAR(255) NOT NULL,
  purpose VARCHAR(32) NOT NULL,
  code_hash VARCHAR(255) NOT NULL,
  expires_at TIMESTAMP(3) NOT NULL,
  consumed_at TIMESTAMP(3) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY idx_verification_lookup (channel, target, purpose, expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS refresh_tokens (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  token_hash CHAR(64) NOT NULL,
  remember_me BOOLEAN NOT NULL DEFAULT FALSE,
  expires_at TIMESTAMP(3) NOT NULL,
  revoked_at TIMESTAMP(3) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_refresh_token_hash (token_hash),
  KEY idx_refresh_user (user_id, revoked_at, expires_at),
  CONSTRAINT fk_refresh_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS tech_knowledge (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  slug VARCHAR(100) NOT NULL,
  name VARCHAR(150) NOT NULL,
  category VARCHAR(80) NOT NULL,
  summary VARCHAR(1000) NOT NULL,
  beginner_content MEDIUMTEXT NOT NULL,
  project_usage MEDIUMTEXT NULL,
  related_slugs JSON NULL,
  sort_order INT NOT NULL DEFAULT 0,
  is_published BOOLEAN NOT NULL DEFAULT TRUE,
  created_by BIGINT NULL,
  updated_by BIGINT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_tech_slug (slug),
  KEY idx_tech_category_order (category, sort_order),
  CONSTRAINT fk_tech_created_by FOREIGN KEY (created_by) REFERENCES users(id) ON DELETE SET NULL,
  CONSTRAINT fk_tech_updated_by FOREIGN KEY (updated_by) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS markdown_imports (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  file_name VARCHAR(255) NOT NULL,
  content LONGTEXT NOT NULL,
  parse_status VARCHAR(32) NOT NULL DEFAULT 'COMPLETED',
  parse_error TEXT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  KEY idx_markdown_user_created (user_id, created_at),
  CONSTRAINT fk_markdown_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS questions (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  owner_id BIGINT NULL,
  source_type VARCHAR(32) NOT NULL DEFAULT 'PRESET',
  source_ref_id BIGINT NULL,
  title VARCHAR(1000) NOT NULL,
  answer MEDIUMTEXT NULL,
  explanation MEDIUMTEXT NULL,
  tags JSON NULL,
  difficulty VARCHAR(24) NOT NULL DEFAULT 'BEGINNER',
  visibility VARCHAR(24) NOT NULL DEFAULT 'PUBLIC',
  published BOOLEAN NOT NULL DEFAULT TRUE,
  review_status VARCHAR(24) NOT NULL DEFAULT 'APPROVED',
  review_comment TEXT NULL,
  approved_version_id BIGINT NULL,
  current_version_no INT NOT NULL DEFAULT 1,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  KEY idx_questions_owner (owner_id, updated_at),
  KEY idx_questions_public (published, review_status, difficulty),
  KEY idx_questions_source (source_type, source_ref_id),
  CONSTRAINT fk_questions_owner FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS question_versions (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  question_id BIGINT NOT NULL,
  version_no INT NOT NULL,
  title VARCHAR(1000) NOT NULL,
  answer MEDIUMTEXT NULL,
  explanation MEDIUMTEXT NULL,
  tags JSON NULL,
  difficulty VARCHAR(24) NOT NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
  review_comment TEXT NULL,
  created_by BIGINT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_question_version (question_id, version_no),
  KEY idx_question_version_status (question_id, status),
  CONSTRAINT fk_qv_question FOREIGN KEY (question_id) REFERENCES questions(id) ON DELETE CASCADE,
  CONSTRAINT fk_qv_created_by FOREIGN KEY (created_by) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Add the circular reference only once (question_versions is created after questions).
SET @approved_fk_exists := (
  SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
  WHERE CONSTRAINT_SCHEMA = DATABASE()
    AND TABLE_NAME = 'questions'
    AND CONSTRAINT_NAME = 'fk_question_approved_version'
);
SET @approved_fk_sql := IF(
  @approved_fk_exists = 0,
  'ALTER TABLE questions ADD CONSTRAINT fk_question_approved_version FOREIGN KEY (approved_version_id) REFERENCES question_versions(id) ON DELETE SET NULL',
  'SELECT 1'
);
PREPARE approved_fk_stmt FROM @approved_fk_sql;
EXECUTE approved_fk_stmt;
DEALLOCATE PREPARE approved_fk_stmt;

CREATE TABLE IF NOT EXISTS question_favorites (
  user_id BIGINT NOT NULL,
  question_id BIGINT NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (user_id, question_id),
  CONSTRAINT fk_favorite_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT fk_favorite_question FOREIGN KEY (question_id) REFERENCES questions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS resumes (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  file_name VARCHAR(255) NOT NULL,
  oss_object_key VARCHAR(500) NOT NULL,
  content_type VARCHAR(100) NOT NULL DEFAULT 'application/pdf',
  extracted_text LONGTEXT NULL,
  parse_status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
  parse_error TEXT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  KEY idx_resume_user (user_id, created_at),
  CONSTRAINT fk_resume_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS interviews (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  resume_id BIGINT NULL,
  mode VARCHAR(32) NOT NULL,
  difficulty VARCHAR(24) NOT NULL,
  question_count INT NOT NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'IN_PROGRESS',
  current_index INT NOT NULL DEFAULT 0,
  score DECIMAL(5,2) NULL,
  score_dimensions JSON NULL,
  summary MEDIUMTEXT NULL,
  started_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  completed_at TIMESTAMP(3) NULL,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  -- MySQL allows many NULLs in a unique index. Only active rows expose the
  -- user id here, so this is a database-level final guard for one active
  -- interview per user even if more than one backend instance is running.
  active_user_id BIGINT GENERATED ALWAYS AS (
    CASE WHEN status = 'IN_PROGRESS' THEN user_id ELSE NULL END
  ) VIRTUAL,
  KEY idx_interviews_user_status (user_id, status),
  KEY idx_interviews_user_time (user_id, started_at),
  UNIQUE KEY uk_interviews_one_active_user (active_user_id),
  CONSTRAINT chk_interviews_fixed_question_count CHECK (question_count = 10),
  CONSTRAINT fk_interview_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT fk_interview_resume FOREIGN KEY (resume_id) REFERENCES resumes(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS interview_questions (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  interview_id BIGINT NOT NULL,
  question_id BIGINT NULL,
  sequence_no INT NOT NULL,
  question_snapshot TEXT NOT NULL,
  reference_answer_snapshot MEDIUMTEXT NULL,
  explanation_snapshot MEDIUMTEXT NULL,
  difficulty VARCHAR(24) NOT NULL,
  answer_deadline_seconds INT NOT NULL,
  -- NULL until this question becomes current. This timestamp, not a browser
  -- clock, starts the authoritative answer window.
  opened_at TIMESTAMP(3) NULL,
  answered_at TIMESTAMP(3) NULL,
  answer_text MEDIUMTEXT NULL,
  score DECIMAL(5,2) NULL,
  score_dimensions JSON NULL,
  feedback MEDIUMTEXT NULL,
  UNIQUE KEY uk_interview_question_seq (interview_id, sequence_no),
  KEY idx_iq_question (question_id),
  CONSTRAINT chk_iq_answer_deadline CHECK (answer_deadline_seconds IN (120, 180, 300)),
  CONSTRAINT fk_iq_interview FOREIGN KEY (interview_id) REFERENCES interviews(id) ON DELETE CASCADE,
  CONSTRAINT fk_iq_question FOREIGN KEY (question_id) REFERENCES questions(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Existing deployments need the two new columns and unique key as well.
-- Do not silently discard data if historical rows violate the invariant: the
-- unique-index DDL intentionally fails so an operator can resolve duplicate
-- active interviews explicitly before rerunning this migration.
SET @iq_opened_at_exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'interview_questions'
    AND COLUMN_NAME = 'opened_at'
);
SET @iq_opened_at_sql := IF(
  @iq_opened_at_exists = 0,
  'ALTER TABLE interview_questions ADD COLUMN opened_at TIMESTAMP(3) NULL AFTER answer_deadline_seconds',
  'SELECT 1'
);
PREPARE iq_opened_at_stmt FROM @iq_opened_at_sql;
EXECUTE iq_opened_at_stmt;
DEALLOCATE PREPARE iq_opened_at_stmt;

SET @active_user_id_exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'interviews'
    AND COLUMN_NAME = 'active_user_id'
);
SET @active_user_id_sql := IF(
  @active_user_id_exists = 0,
  'ALTER TABLE interviews ADD COLUMN active_user_id BIGINT GENERATED ALWAYS AS (CASE WHEN status = ''IN_PROGRESS'' THEN user_id ELSE NULL END) VIRTUAL',
  'SELECT 1'
);
PREPARE active_user_id_stmt FROM @active_user_id_sql;
EXECUTE active_user_id_stmt;
DEALLOCATE PREPARE active_user_id_stmt;

SET @one_active_interview_index_exists := (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'interviews'
    AND INDEX_NAME = 'uk_interviews_one_active_user'
);
SET @one_active_interview_index_sql := IF(
  @one_active_interview_index_exists = 0,
  'ALTER TABLE interviews ADD UNIQUE KEY uk_interviews_one_active_user (active_user_id)',
  'SELECT 1'
);
PREPARE one_active_interview_index_stmt FROM @one_active_interview_index_sql;
EXECUTE one_active_interview_index_stmt;
DEALLOCATE PREPARE one_active_interview_index_stmt;

CREATE TABLE IF NOT EXISTS learning_progress (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  technology_slug VARCHAR(100) NOT NULL,
  mastery_score DECIMAL(5,2) NOT NULL DEFAULT 0,
  practiced_count INT NOT NULL DEFAULT 0,
  correct_count INT NOT NULL DEFAULT 0,
  completed_chapters JSON NULL,
  weak_points JSON NULL,
  streak_days INT NOT NULL DEFAULT 0,
  last_practiced_at TIMESTAMP(3) NULL,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_progress_user_tech (user_id, technology_slug),
  CONSTRAINT fk_progress_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS outbox_events (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  aggregate_type VARCHAR(80) NOT NULL,
  aggregate_id BIGINT NOT NULL,
  event_type VARCHAR(120) NOT NULL,
  payload JSON NOT NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
  retry_count INT NOT NULL DEFAULT 0,
  published_at TIMESTAMP(3) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY idx_outbox_pending (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS vector_documents (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  source_type VARCHAR(32) NOT NULL,
  source_id BIGINT NOT NULL,
  version_no INT NULL,
  es_document_id VARCHAR(200) NULL,
  content_hash CHAR(64) NOT NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_vector_source_version (source_type, source_id, version_no),
  KEY idx_vector_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Multi-tenant control-plane tables. Workspace business data lives in a
-- dedicated database created from workspace-schema.sql.
CREATE TABLE IF NOT EXISTS tenants (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  tenant_type VARCHAR(24) NOT NULL DEFAULT 'PERSONAL',
  name VARCHAR(200) NOT NULL,
  owner_user_id BIGINT NOT NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
  plan_code VARCHAR(64) NOT NULL DEFAULT 'FREE',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  KEY idx_tenant_owner (owner_user_id, status),
  UNIQUE KEY uk_personal_tenant_owner (tenant_type, owner_user_id),
  CONSTRAINT fk_tenant_owner FOREIGN KEY (owner_user_id) REFERENCES users(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS tenant_members (
  tenant_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  role_code VARCHAR(40) NOT NULL DEFAULT 'MEMBER',
  status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
  invited_by BIGINT NULL,
  joined_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (tenant_id, user_id),
  KEY idx_tenant_members_user (user_id, status),
  CONSTRAINT fk_tenant_member_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE CASCADE,
  CONSTRAINT fk_tenant_member_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT fk_tenant_member_invited_by FOREIGN KEY (invited_by) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS roles (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  scope VARCHAR(24) NOT NULL,
  code VARCHAR(40) NOT NULL,
  name VARCHAR(100) NOT NULL,
  system_defined BOOLEAN NOT NULL DEFAULT TRUE,
  UNIQUE KEY uk_role_scope_code (scope, code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS permissions (
  code VARCHAR(80) PRIMARY KEY,
  name VARCHAR(120) NOT NULL,
  description VARCHAR(500) NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS role_permissions (
  role_id BIGINT NOT NULL,
  permission_code VARCHAR(80) NOT NULL,
  PRIMARY KEY (role_id, permission_code),
  CONSTRAINT fk_role_permission_role FOREIGN KEY (role_id) REFERENCES roles(id) ON DELETE CASCADE,
  CONSTRAINT fk_role_permission_permission FOREIGN KEY (permission_code) REFERENCES permissions(code) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS workspaces (
  id CHAR(36) PRIMARY KEY,
  tenant_id BIGINT NOT NULL,
  owner_user_id BIGINT NOT NULL,
  name VARCHAR(200) NOT NULL,
  company_name VARCHAR(200) NULL,
  position_name VARCHAR(200) NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'PROVISIONING',
  isolation_mode VARCHAR(24) NOT NULL DEFAULT 'DATABASE',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted_at TIMESTAMP(3) NULL,
  KEY idx_workspace_tenant (tenant_id, status, updated_at),
  KEY idx_workspace_owner (owner_user_id, status),
  CONSTRAINT fk_workspace_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE CASCADE,
  CONSTRAINT fk_workspace_owner FOREIGN KEY (owner_user_id) REFERENCES users(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS workspace_members (
  workspace_id CHAR(36) NOT NULL,
  user_id BIGINT NOT NULL,
  role_code VARCHAR(40) NOT NULL DEFAULT 'WORKSPACE_OWNER',
  status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
  invited_by BIGINT NULL,
  joined_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (workspace_id, user_id),
  KEY idx_workspace_member_user (user_id, status),
  CONSTRAINT fk_workspace_member_workspace FOREIGN KEY (workspace_id) REFERENCES workspaces(id) ON DELETE CASCADE,
  CONSTRAINT fk_workspace_member_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT fk_workspace_member_invited_by FOREIGN KEY (invited_by) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS workspace_databases (
  workspace_id CHAR(36) PRIMARY KEY,
  database_name VARCHAR(128) NOT NULL,
  database_host VARCHAR(255) NOT NULL,
  database_port INT NOT NULL DEFAULT 3306,
  database_username VARCHAR(128) NOT NULL,
  database_password_ciphertext TEXT NOT NULL,
  schema_version VARCHAR(64) NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'PROVISIONING',
  last_error TEXT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_workspace_database_name (database_name),
  CONSTRAINT fk_workspace_database_workspace FOREIGN KEY (workspace_id) REFERENCES workspaces(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS workspace_provision_tasks (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  workspace_id CHAR(36) NOT NULL,
  task_type VARCHAR(32) NOT NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
  retry_count INT NOT NULL DEFAULT 0,
  error_message TEXT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  KEY idx_workspace_task_status (status, created_at),
  CONSTRAINT fk_workspace_task_workspace FOREIGN KEY (workspace_id) REFERENCES workspaces(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS llm_credentials (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  provider VARCHAR(40) NOT NULL,
  base_url VARCHAR(500) NOT NULL,
  model_name VARCHAR(160) NOT NULL,
  token_ciphertext TEXT NOT NULL,
  token_last4 CHAR(4) NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'NOT_TESTED',
  last_tested_at TIMESTAMP(3) NULL,
  last_error VARCHAR(1000) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_llm_user_provider (user_id, provider),
  CONSTRAINT fk_llm_credential_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS audit_logs (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NULL,
  tenant_id BIGINT NULL,
  workspace_id CHAR(36) NULL,
  action VARCHAR(120) NOT NULL,
  resource_type VARCHAR(80) NOT NULL,
  resource_id VARCHAR(128) NULL,
  metadata JSON NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY idx_audit_user_time (user_id, created_at),
  KEY idx_audit_workspace_time (workspace_id, created_at),
  CONSTRAINT fk_audit_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL,
  CONSTRAINT fk_audit_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE SET NULL,
  CONSTRAINT fk_audit_workspace FOREIGN KEY (workspace_id) REFERENCES workspaces(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS generation_tasks (
  id CHAR(36) PRIMARY KEY,
  workspace_id CHAR(36) NOT NULL,
  user_id BIGINT NOT NULL,
  credential_id BIGINT NULL,
  task_type VARCHAR(48) NOT NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
  progress INT NOT NULL DEFAULT 0,
  input_snapshot JSON NULL,
  result_summary JSON NULL,
  error_message TEXT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  started_at TIMESTAMP(3) NULL,
  finished_at TIMESTAMP(3) NULL,
  KEY idx_generation_workspace_status (workspace_id, status, created_at),
  KEY idx_generation_user_created (user_id, created_at),
  CONSTRAINT fk_generation_workspace FOREIGN KEY (workspace_id) REFERENCES workspaces(id) ON DELETE CASCADE,
  CONSTRAINT fk_generation_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT fk_generation_credential FOREIGN KEY (credential_id) REFERENCES llm_credentials(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS invitations (
  id CHAR(36) PRIMARY KEY,
  tenant_id BIGINT NOT NULL,
  workspace_id CHAR(36) NULL,
  invite_email VARCHAR(255) NOT NULL,
  role_code VARCHAR(40) NOT NULL,
  token_hash CHAR(64) NOT NULL,
  invited_by BIGINT NOT NULL,
  expires_at TIMESTAMP(3) NOT NULL,
  accepted_at TIMESTAMP(3) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_invitation_token (token_hash),
  KEY idx_invitation_email (invite_email, accepted_at, expires_at),
  CONSTRAINT fk_invitation_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE CASCADE,
  CONSTRAINT fk_invitation_workspace FOREIGN KEY (workspace_id) REFERENCES workspaces(id) ON DELETE CASCADE,
  CONSTRAINT fk_invitation_user FOREIGN KEY (invited_by) REFERENCES users(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO roles (scope, code, name, system_defined) VALUES
  ('PLATFORM', 'ADMIN', '平台管理员', TRUE),
  ('PLATFORM', 'USER', '普通用户', TRUE),
  ('TENANT', 'TENANT_OWNER', '企业所有者', TRUE),
  ('TENANT', 'TENANT_ADMIN', '企业管理员', TRUE),
  ('TENANT', 'MEMBER', '企业成员', TRUE),
  ('WORKSPACE', 'WORKSPACE_OWNER', '工作区所有者', TRUE),
  ('WORKSPACE', 'EDITOR', '工作区编辑者', TRUE),
  ('WORKSPACE', 'INTERVIEWER', '面试执行者', TRUE),
  ('WORKSPACE', 'VIEWER', '工作区查看者', TRUE)
ON DUPLICATE KEY UPDATE name = VALUES(name);

INSERT INTO permissions (code, name, description) VALUES
  ('platform:admin', '平台管理', '管理平台级资源'),
  ('tenant:manage', '租户管理', '管理企业租户和成员'),
  ('workspace:read', '查看工作区', '查看工作区资料和结果'),
  ('workspace:write', '编辑工作区', '编辑工作区资料和题目'),
  ('workspace:manage', '管理工作区', '管理工作区成员和生命周期'),
  ('ai:use', '使用 AI', '调用工作区 AI 能力'),
  ('ai:configure', '配置 AI', '管理个人 LLM 凭证')
ON DUPLICATE KEY UPDATE name = VALUES(name), description = VALUES(description);
