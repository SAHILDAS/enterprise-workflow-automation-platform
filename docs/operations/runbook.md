# Operations runbook

## Health and metrics

| Endpoint | Use |
| --- | --- |
| `/actuator/health/liveness` | restart the container if this fails |
| `/actuator/health/readiness` | send traffic only when UP (includes the database) |
| `/actuator/prometheus` | metrics (requires `admin` when security is on; not exposed through the UI proxy) |

Useful metrics:

| Metric | Meaning |
| --- | --- |
| `workflow_engine_events_total{type}` | runs started / completed / failed, approvals requested |
| `workflow_engine_step_duration_seconds{type,outcome}` | step latency and outcomes per type |
| `workflow_engine_steps_in_flight` | steps currently executing on this instance |
| `platform_outbox_pending` | events not yet published (grows while Kafka is off or down) |
| `platform_outbox_published_total`, `platform_outbox_failures_total` | relay throughput / errors |
| `platform_sqs_messages_total{consumer,outcome}` | SQS messages processed / failed (AWS) |
| `resilience4j_circuitbreaker_state{name="workflowService"}` | execution-service → workflow-service circuit breaker |

**Logs:**
- Format: JSON (ECS) in the `prod` profile.
- Correlation: every line carries `traceId`/`spanId`. HTTP requests also carry `requestId`; engine lines carry `executionId` and `stepKey`.
- Problem responses include the same `requestId`, so a user-reported error can be found directly.

**Tracing:** set `MANAGEMENT_OTLP_TRACING_ENDPOINT` (e.g. `http://otel-collector:4318/v1/traces`) to export traces. Sampling is set with `TRACING_SAMPLING_PROBABILITY`: 1.0 locally, 0.1 in prod.

## Common situations

### A run is stuck in RUNNING

1. **Check the steps:** `GET /executions/{id}`. A step in `RUNNING` holds a lease (`lockedUntil`, 5 minutes by default).
2. **Worker died:** the maintenance job (every 30 s) retries the step once its lease expires. It counts as a failed attempt.
3. **Step is due but not running:** if the step is `SCHEDULED` with a `nextRunAt` in the past, check that the scheduler is enabled (`ENGINE_ENABLED`) and look for `Could not claim steps` in the logs.

### A run is waiting forever

- **APPROVAL with no `expiresAfter`:** it waits for a decision. Find it on the Approvals page.
- **Cancelling:** `POST /executions/{id}/cancel`.

### Many runs failed because a downstream API was down

Retry each one once the API is back: `POST /executions/{id}/retry`. It resumes at the failed
step with a fresh attempt budget. To list them:
`GET /executions?status=FAILED&workflowId=...`.

### Outbox backlog (`platform_outbox_pending` keeps growing)

| Situation | What to do |
| --- | --- |
| `MESSAGING_BROKER=none` | Expected; events will be published once a broker is configured. |
| Relay is failing | Look for `Outbox publish failed` warnings. Rows retry with backoff up to 5 minutes; `attempts` and `last_error` are on each row: `SELECT event_type, attempts, last_error FROM outbox_events WHERE published_at IS NULL ORDER BY created_at LIMIT 20;` |

### Messages in the SQS dead-letter queue (AWS)

`workflow-platform-workflow-stats-dlq` holds execution events the stats consumer failed to
process 5 times. Look at them in the SQS console (*Send and receive messages → Poll*). After
fixing the cause, use *Start DLQ redrive* to move them back; duplicates are ignored.

### Messages on a dead-letter topic (Kafka)

`execution.lifecycle.events.DLT` holds records the run-statistics consumer couldn't process
after retries, or that were malformed.
1. **Inspect** them with Kafka UI (`docker compose --profile tools up kafka-ui`, <http://localhost:8085>).
2. **Fix and replay:** after fixing the cause, re-publish to the original topic. Duplicates are ignored (`processed_events`).

### "Concurrent modification" / 412 errors for users

Two people edited the same workflow or draft, and the later save was rejected instead of
silently overwriting the first. The version editor offers to reload; elsewhere, reloading the
page is enough. This is expected behaviour, not an incident.

### Database migrations

- **When they run:** Flyway runs on startup. In compose, execution-service starts after workflow-service so the two never migrate at the same time.
- **History tables:** `flyway_schema_history` (workflow) and `execution_flyway_schema_history` (execution).
- **Failure:** a failed migration stops the service from starting. Fix it forward with a new migration; never edit an applied one.

## Scaling

| Component | How it scales |
| --- | --- |
| execution-service | Horizontally. Each instance gets its own worker id; `SKIP LOCKED` keeps claims disjoint. Tune `ENGINE_MAX_CONCURRENCY` per instance and `DB_POOL_SIZE`. |
| workflow-service | Stateless; scale horizontally. |
| Kafka consumers | Scale up to the partition count (3 by default). |
| Database | The main bottleneck. Watch `hikaricp_connections_pending`. |
