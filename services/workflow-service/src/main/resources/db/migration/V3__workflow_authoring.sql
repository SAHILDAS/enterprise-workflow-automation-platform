-- Workflow: active version pointer, archive time and run statistics.
ALTER TABLE workflows
    ADD COLUMN active_version_number INTEGER,
    ADD COLUMN archived_at TIMESTAMPTZ,
    ADD COLUMN run_count BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN failure_count BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN last_run_at TIMESTAMPTZ,
    ADD COLUMN last_run_status VARCHAR(30);

-- Versions: publish metadata and optimistic locking. "definition" was never used; steps live
-- in workflow_steps.
ALTER TABLE workflow_versions
    DROP COLUMN definition,
    ADD COLUMN change_note VARCHAR(500),
    ADD COLUMN updated_at TIMESTAMPTZ,
    ADD COLUMN published_at TIMESTAMPTZ,
    ADD COLUMN published_by VARCHAR(100),
    ADD COLUMN lock_version BIGINT NOT NULL DEFAULT 0;

UPDATE workflow_versions SET updated_at = created_at;
ALTER TABLE workflow_versions ALTER COLUMN updated_at SET NOT NULL;

UPDATE workflow_versions SET status = 'PUBLISHED', published_at = created_at WHERE status = 'ACTIVE';

-- At most one editable draft per workflow.
CREATE UNIQUE INDEX ux_workflow_versions_one_draft ON workflow_versions (workflow_id) WHERE status = 'DRAFT';

-- Steps: stable keys, explicit routing and per-step timeout.
ALTER TABLE workflow_steps RENAME COLUMN configuration TO config;
ALTER TABLE workflow_steps
    ADD COLUMN step_key VARCHAR(64),
    ADD COLUMN timeout_seconds INTEGER,
    ADD COLUMN next_step_key VARCHAR(64),
    ADD COLUMN branches JSONB;

UPDATE workflow_steps SET step_key = 'step_' || sequence || '_' || left(id::text, 8) WHERE step_key IS NULL;
UPDATE workflow_steps SET step_type = 'HTTP' WHERE step_type = 'TASK';
UPDATE workflow_steps SET step_type = 'NOTIFICATION' WHERE step_type = 'EVENT';

ALTER TABLE workflow_steps ALTER COLUMN step_key SET NOT NULL;
ALTER TABLE workflow_steps
    ADD CONSTRAINT uk_workflow_step_key UNIQUE (workflow_version_id, step_key);

-- Transactional outbox and consumer de-duplication. Shared by every service in this database
-- (rows are partitioned by "source"), hence IF NOT EXISTS: keep in sync with execution-service.
CREATE TABLE IF NOT EXISTS outbox_events (
    id              UUID PRIMARY KEY,
    source          VARCHAR(100) NOT NULL,
    topic           VARCHAR(200) NOT NULL,
    aggregate_type  VARCHAR(100) NOT NULL,
    aggregate_id    VARCHAR(100) NOT NULL,
    event_type      VARCHAR(100) NOT NULL,
    envelope        JSONB        NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    published_at    TIMESTAMPTZ,
    attempts        INTEGER      NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ  NOT NULL,
    last_error      TEXT
);

CREATE INDEX IF NOT EXISTS idx_outbox_events_pending
    ON outbox_events (source, next_attempt_at) WHERE published_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_outbox_events_published
    ON outbox_events (source, published_at) WHERE published_at IS NOT NULL;

CREATE TABLE IF NOT EXISTS processed_events (
    event_id     UUID         NOT NULL,
    consumer     VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (event_id, consumer)
);
