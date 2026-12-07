-- Run against the platform schema after the existing users and resumes tables are present.

SET @ats_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'resumes' AND column_name = 'file_name'),
    'SELECT 1', 'ALTER TABLE resumes ADD COLUMN file_name VARCHAR(255) NULL');
PREPARE ats_statement FROM @ats_ddl;
EXECUTE ats_statement;
DEALLOCATE PREPARE ats_statement;

SET @ats_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'resumes' AND column_name = 'file_size'),
    'SELECT 1', 'ALTER TABLE resumes ADD COLUMN file_size BIGINT NULL');
PREPARE ats_statement FROM @ats_ddl;
EXECUTE ats_statement;
DEALLOCATE PREPARE ats_statement;

SET @ats_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'resumes' AND column_name = 'content_type'),
    'SELECT 1', 'ALTER TABLE resumes ADD COLUMN content_type VARCHAR(120) NULL');
PREPARE ats_statement FROM @ats_ddl;
EXECUTE ats_statement;
DEALLOCATE PREPARE ats_statement;

SET @ats_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'resumes' AND column_name = 'resume_hash'),
    'SELECT 1', 'ALTER TABLE resumes ADD COLUMN resume_hash VARCHAR(64) NULL');
PREPARE ats_statement FROM @ats_ddl;
EXECUTE ats_statement;
DEALLOCATE PREPARE ats_statement;

SET @ats_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'resumes' AND column_name = 'storage_public_id'),
    'SELECT 1', 'ALTER TABLE resumes ADD COLUMN storage_public_id VARCHAR(255) NULL');
PREPARE ats_statement FROM @ats_ddl;
EXECUTE ats_statement;
DEALLOCATE PREPARE ats_statement;

CREATE TABLE IF NOT EXISTS resume_analyses (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    resume_id INT NULL,
    resume_name VARCHAR(255),
    analysis_mode VARCHAR(32) NOT NULL,
    candidate_level VARCHAR(32) NOT NULL,
    target_role VARCHAR(255),
    company_name VARCHAR(255),
    job_description TEXT,
    ats_score DECIMAL(5,2),
    score_classification VARCHAR(64),
    score_breakdown LONGTEXT,
    analysis_result LONGTEXT,
    resume_hash VARCHAR(64),
    cache_key VARCHAR(64),
    status VARCHAR(32) NOT NULL,
    scoring_version VARCHAR(32),
    prompt_version VARCHAR(32),
    model_version VARCHAR(64),
    ai_used BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    INDEX idx_ra_user_id (user_id),
    INDEX idx_ra_resume_id (resume_id),
    INDEX idx_ra_created_at (created_at),
    INDEX idx_ra_cache_key (cache_key),
    CONSTRAINT fk_ats_analysis_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT fk_ats_analysis_resume FOREIGN KEY (resume_id) REFERENCES resumes (resume_id) ON DELETE SET NULL
);

CREATE TABLE IF NOT EXISTS resume_operation_quota (
    user_id INT NOT NULL,
    quota_day DATE NOT NULL,
    operation VARCHAR(16) NOT NULL,
    attempts INT NOT NULL,
    PRIMARY KEY (user_id, quota_day, operation),
    CONSTRAINT fk_resume_quota_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE
);
