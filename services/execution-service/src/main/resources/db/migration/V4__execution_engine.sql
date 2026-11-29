-- Executions: frozen definition, run context and scheduling metadata.
ALTER TABLE workflow_executions
    ADD COLUMN workflow_name VARCHAR(200),
    ADD COLUMN version_number INTEGER,
    ADD COLUMN definition_snapshot JSONB,
    ADD COLUMN context JSONB,
    ADD COLUMN current_step_key VARCHAR(64),
    ADD COLUMN idempotency_key VARCHAR(200),
    ADD COLUMN trigger_type VARCHAR(30) NOT NULL DEFAULT 'API',
    ADD COLUMN created_at TIMESTAMPTZ,
    ADD COLUMN updated_at TIMESTAMPTZ,
    ADD COLUMN deadline_at TIMESTAMPTZ;

UPDATE workflow_executions SET created_at = started_at, updated_at = coalesce(completed_at, started_at);
ALTER TABLE workflow_executions
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL,
    ALTER COLUMN started_at DROP NOT NULL,
    ALTER COLUMN started_at DROP DEFAULT;

CREATE UNIQUE INDEX ux_workflow_executions_idempotency
    ON workflow_executions (idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX idx_workflow_executions_created ON workflow_executions (created_at DESC);
CREATE INDEX idx_workflow_executions_deadline
    ON workflow_executions (deadline_at) WHERE status IN ('RUNNING', 'WAITING');

-- Steps: work-queue columns (lease, schedule) and approval decision.
ALTER TABLE step_executions RENAME COLUMN retry_count TO attempt;
UPDATE step_executions SET attempt = attempt + 1;
ALTER TABLE step_executions ALTER COLUMN attempt SET DEFAULT 1;

ALTER TABLE step_executions
    DROP COLUMN input_payload,
    ADD COLUMN step_key VARCHAR(64),
    ADD COLUMN created_at TIMESTAMPTZ,
    ADD COLUMN next_run_at TIMESTAMPTZ,
    ADD COLUMN wait_until TIMESTAMPTZ,
    ADD COLUMN locked_by VARCHAR(100),
    ADD COLUMN locked_until TIMESTAMPTZ,
    ADD COLUMN approval_assignees TEXT[],
    ADD COLUMN decision VARCHAR(20),
    ADD COLUMN decided_by VARCHAR(100),
    ADD COLUMN decision_comment TEXT,
    ADD COLUMN decided_at TIMESTAMPTZ;

UPDATE step_executions SET created_at = coalesce(started_at, now());
ALTER TABLE step_executions ALTER COLUMN created_at SET NOT NULL;
-- Legacy PENDING steps become SCHEDULED without a run time, so the engine never picks them up.
UPDATE step_executions SET status = 'SCHEDULED' WHERE status = 'PENDING';

CREATE INDEX idx_step_executions_due ON step_executions (next_run_at)
    WHERE status IN ('SCHEDULED', 'RETRY_SCHEDULED', 'WAITING', 'WAITING_APPROVAL');
CREATE INDEX idx_step_executions_leases ON step_executions (locked_until) WHERE status = 'RUNNING';
CREATE INDEX idx_step_executions_approvals ON step_executions (created_at) WHERE status = 'WAITING_APPROVAL';

-- Audit timeline.
CREATE TABLE execution_events (
    id           UUID PRIMARY KEY,
    execution_id UUID        NOT NULL REFERENCES workflow_executions (id) ON DELETE CASCADE,
    step_key     VARCHAR(64),
    type         VARCHAR(50) NOT NULL,
    message      TEXT,
    details      JSONB,
    actor        VARCHAR(100),
    occurred_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_execution_events_execution ON execution_events (execution_id, occurred_at);

-- Transactional outbox and consumer de-duplication. Shared by every service in this database
-- (rows are partitioned by "source"), hence IF NOT EXISTS: keep in sync with workflow-service.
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
