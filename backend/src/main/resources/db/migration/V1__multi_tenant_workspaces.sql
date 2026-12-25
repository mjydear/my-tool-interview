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
