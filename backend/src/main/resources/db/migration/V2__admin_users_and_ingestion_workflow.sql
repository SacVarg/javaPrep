-- Backend Interview Academy - V2 rework
-- Forward-only additions: admin-managed username accounts, question review/publication,
-- frequently-asked flag, and end-to-end URL ingestion content/question workflow.
-- Existing rows are preserved; existing accounts remain active and email-login compatible.

-- ---------------------------------------------------------------------------
-- Accounts: username + active flag (email stays optional for legacy/registered users)
-- ---------------------------------------------------------------------------
ALTER TABLE users ADD COLUMN username VARCHAR(60);
ALTER TABLE users ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE users ALTER COLUMN email DROP NOT NULL;
CREATE UNIQUE INDEX uq_users_username_lower ON users (lower(username)) WHERE username IS NOT NULL;
CREATE INDEX idx_users_active ON users(active);

-- ---------------------------------------------------------------------------
-- Questions: draft/published review workflow + frequently asked marker
-- ---------------------------------------------------------------------------
ALTER TABLE questions ADD COLUMN publication_status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED';
ALTER TABLE questions ADD COLUMN frequently_asked BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE questions ADD COLUMN source_resource_id BIGINT REFERENCES learning_resources(id) ON DELETE SET NULL;
ALTER TABLE questions ADD COLUMN ingestion_job_id BIGINT REFERENCES resource_ingestion_jobs(id) ON DELETE SET NULL;
ALTER TABLE questions ADD CONSTRAINT chk_questions_publication
    CHECK (publication_status IN ('DRAFT', 'PUBLISHED'));
CREATE INDEX idx_questions_publication ON questions(publication_status);
CREATE INDEX idx_questions_frequent ON questions(frequently_asked);
CREATE INDEX idx_questions_source_resource ON questions(source_resource_id);

-- ---------------------------------------------------------------------------
-- Learning resources: extracted excerpt for admin review + publish state
-- ---------------------------------------------------------------------------
ALTER TABLE learning_resources ADD COLUMN extracted_content TEXT;
ALTER TABLE learning_resources ADD COLUMN publication_status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED';
ALTER TABLE learning_resources ADD COLUMN ingestion_job_id BIGINT REFERENCES resource_ingestion_jobs(id) ON DELETE SET NULL;
ALTER TABLE learning_resources ADD CONSTRAINT chk_resources_publication
    CHECK (publication_status IN ('DRAFT', 'PUBLISHED'));
CREATE INDEX idx_resources_publication ON learning_resources(publication_status);
CREATE INDEX idx_resources_ingestion_job ON learning_resources(ingestion_job_id);

-- ---------------------------------------------------------------------------
-- Ingestion jobs: classification, extracted content state, AI question generation state
-- ---------------------------------------------------------------------------
ALTER TABLE resource_ingestion_jobs ADD COLUMN subject_id BIGINT REFERENCES subjects(id) ON DELETE SET NULL;
ALTER TABLE resource_ingestion_jobs ADD COLUMN topic_label VARCHAR(140);
ALTER TABLE resource_ingestion_jobs ADD COLUMN generation_status VARCHAR(20) NOT NULL DEFAULT 'NOT_STARTED';
ALTER TABLE resource_ingestion_jobs ADD COLUMN generation_message TEXT;
ALTER TABLE resource_ingestion_jobs ADD COLUMN question_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE resource_ingestion_jobs ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE resource_ingestion_jobs ADD COLUMN approved_at TIMESTAMPTZ;

ALTER TABLE resource_ingestion_jobs DROP CONSTRAINT chk_job_status;
ALTER TABLE resource_ingestion_jobs ADD CONSTRAINT chk_job_status
    CHECK (status IN ('PENDING', 'FETCHING', 'RUNNING', 'COMPLETED', 'REVIEW', 'PUBLISHED', 'FAILED', 'REJECTED', 'DUPLICATE'));
ALTER TABLE resource_ingestion_jobs ADD CONSTRAINT chk_job_generation_status
    CHECK (generation_status IN ('NOT_STARTED', 'NOT_CONFIGURED', 'GENERATED', 'FAILED', 'SKIPPED'));
CREATE INDEX idx_jobs_subject ON resource_ingestion_jobs(subject_id);
