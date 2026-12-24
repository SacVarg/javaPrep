-- Deterministic Q&A extraction statuses for URL ingestion.
-- Forward-only: existing rows and constraints are preserved/expanded.
ALTER TABLE resource_ingestion_jobs DROP CONSTRAINT IF EXISTS chk_job_generation_status;
ALTER TABLE resource_ingestion_jobs ADD CONSTRAINT chk_job_generation_status
    CHECK (generation_status IN ('NOT_STARTED', 'NOT_CONFIGURED', 'GENERATED', 'EXTRACTED', 'DUPLICATES', 'FAILED', 'SKIPPED'));
