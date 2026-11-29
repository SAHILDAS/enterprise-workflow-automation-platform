-- Time of the event that last set last_run_status, so late or re-delivered events
-- (e.g. from SNS/SQS, which do not guarantee order) cannot overwrite a newer status.
ALTER TABLE workflows ADD COLUMN last_status_at TIMESTAMPTZ;
UPDATE workflows SET last_status_at = last_run_at WHERE last_run_at IS NOT NULL;
