-- Store timestamps with time zone; existing values were written in UTC.
ALTER TABLE workflows
    ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'UTC',
    ALTER COLUMN updated_at TYPE TIMESTAMPTZ USING updated_at AT TIME ZONE 'UTC';

ALTER TABLE workflow_versions
    ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'UTC';

ALTER TABLE workflow_steps
    ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'UTC';

-- Names were only checked for uniqueness in application code (racy). Rename any duplicates
-- that slipped through, keeping the oldest, then enforce it in the database.
UPDATE workflows w
   SET name = left(w.name, 185) || ' (' || left(w.id::text, 8) || ')'
 WHERE EXISTS (
       SELECT 1 FROM workflows o
        WHERE lower(o.name) = lower(w.name)
          AND (o.created_at < w.created_at OR (o.created_at = w.created_at AND o.id < w.id)));

CREATE UNIQUE INDEX ux_workflows_name_lower ON workflows (lower(name));

ALTER TABLE workflows
    ADD COLUMN created_by VARCHAR(100),
    ADD COLUMN updated_by VARCHAR(100);
