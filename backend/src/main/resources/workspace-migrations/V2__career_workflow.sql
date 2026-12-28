ALTER TABLE interviews
  ADD COLUMN current_index INT NOT NULL DEFAULT 0,
  ADD COLUMN question_count INT NOT NULL DEFAULT 0,
  ADD COLUMN difficulty VARCHAR(24) NOT NULL DEFAULT 'INTERMEDIATE',
  ADD COLUMN updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  ADD COLUMN retry_of_interview_id BIGINT NULL,
  ADD COLUMN review_status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
  ADD COLUMN review_error VARCHAR(300) NULL,
  ADD COLUMN review_generated_at TIMESTAMP(3) NULL,
  ADD COLUMN request_key VARCHAR(64) NULL,
  ADD COLUMN active_user_id BIGINT GENERATED ALWAYS AS (CASE WHEN status = 'IN_PROGRESS' THEN user_id ELSE NULL END) VIRTUAL,
  ADD UNIQUE KEY uk_workspace_interview_active_user (active_user_id),
  ADD UNIQUE KEY uk_workspace_interview_request (user_id, request_key);

ALTER TABLE interview_turns
  ADD COLUMN reference_answer_snapshot MEDIUMTEXT NULL,
  ADD COLUMN follow_ups_snapshot JSON NULL,
  ADD COLUMN source_citations_snapshot JSON NULL,
  ADD COLUMN difficulty VARCHAR(24) NOT NULL DEFAULT 'INTERMEDIATE',
  ADD COLUMN opened_at TIMESTAMP(3) NULL,
  ADD COLUMN answer_deadline_seconds INT NOT NULL DEFAULT 120,
  ADD COLUMN answered_at TIMESTAMP(3) NULL;

UPDATE interviews i
   SET question_count = (SELECT COUNT(*) FROM interview_turns t WHERE t.interview_id = i.id);

UPDATE workspace_meta SET schema_version = '2';
