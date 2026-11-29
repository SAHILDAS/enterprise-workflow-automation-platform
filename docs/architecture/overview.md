# Architecture

## Components

```text
                       Browser
                          |
                  ui (React + nginx)          serves the console, proxies /workflow-api and /execution-api
                    |                |
                    v                v
        workflow-service     execution-service
        definitions,         runs workflows:
        versions,            scheduler + step handlers,
        validation,          approvals, retries,
        publishing           timeouts, audit timeline
              |    ^   GET /internal/v1/workflows/{id}/snapshot   |
              |    +-------------------------------------------- -+
              |                                                    |
              +-------------> PostgreSQL <-------------------------+
              |      (one database; each service owns its tables)  |
              |                                                    |
         outbox_events --- relay ---> Kafka <--- relay --- outbox_events
              ^                  workflow.lifecycle.events          |
              |                  execution.lifecycle.events         |
              +---- run statistics consumer <-----------------------+
```

| Module | Responsibility |
| --- | --- |
| `libs/workflow-contracts` | Types both services agree on: `WorkflowDefinitionSnapshot`, `StepDefinition`, `RetryPolicy`, the event envelope and event payloads. |
| `libs/platform-common` | Shared infrastructure: RFC 9457 error responses, request IDs, optimistic-locking ETags, pagination, JWT security, the transactional outbox and relay, idempotent consumers, Kafka dead-lettering, OpenAPI. Loaded as Spring Boot auto-configuration. |
| `services/workflow-service` | Workflow lifecycle and authoring (port 8081). |
| `services/execution-service` | The execution engine (port 8082). |
| `frontend` | Web console (React, Mantine, TanStack Query), served by nginx. |

## Workflow model

```text
Workflow  (DRAFT -> ACTIVE <-> INACTIVE -> ARCHIVED)
  └─ WorkflowVersion  (DRAFT -> PUBLISHED -> DEPRECATED), numbered 1, 2, 3 ...
       └─ WorkflowStep  key, name, type, config, retryPolicy, timeoutSeconds, next, branches
```

- **Workflow creation:** a new workflow comes with an empty draft version 1.
- **Drafts:** at most one draft exists at a time. A new draft copies the latest published version.
- **Publishing** validates the draft and freezes it. The previously published version becomes DEPRECATED. Validation rules:
  - unique keys;
  - every `next` and branch target exists;
  - every step is reachable from the first;
  - no cycles;
  - per-type config is valid ([step types](step-types.md)).
- **Activating** a workflow chooses which published version new runs use. Publishing with `activate: true` does both in one call.
- **Archiving** is permanent.

## How a run works

1. **Start:** `POST /executions` (with an optional `Idempotency-Key`) asks workflow-service for the **snapshot** of the active version. The snapshot is stored on the run, so later publishes never change a run in progress. The first step is scheduled.
2. **Claim:** the **step scheduler** polls `step_executions` for due steps with `SELECT … FOR UPDATE SKIP LOCKED`. It claims them with a lease (default 5 min) in a short transaction.
3. **Execute:** each claimed step runs on a virtual thread **outside** any transaction, through the handler for its type.
4. **Apply the result:** `ExecutionProgressor` locks the run row, then the step row, and applies the outcome:

| Result | Effect |
| --- | --- |
| success | Output stored in the run context. Continue with `next` (or the branch a CONDITION chose); no next step completes the run. |
| retryable failure | Rescheduled with exponential backoff and ±20 % jitter, until `maxAttempts`. |
| permanent failure / attempts used up | Step and run FAILED. |
| waiting | DELAY sleeps until its wake-up time; APPROVAL waits for a decision or expiry. |

5. **Maintenance:** a job reschedules steps whose lease expired (a crashed worker counts as a retryable failure). It also marks runs past their deadline (default 7 days) TIMED_OUT.
6. **Cancel and retry:** cancelling locks the run, so a step finishing at the same moment cannot overwrite it. `retry` resumes a FAILED or TIMED_OUT run at the step that stopped it.

Because the queue lives in PostgreSQL, the engine survives restarts and needs no Kafka. Any number of execution-service instances can run side by side without running a step twice (`ConcurrentClaimIT` tests this). Delivery is **at least once**, so HTTP steps send an `Idempotency-Key: {executionId}:{stepKey}:{attempt}` header for targets to deduplicate.

### Run context

Every run carries a JSON document that templates and conditions read:

```json
{
  "input":     { "...": "the start request's input" },
  "steps":     { "fetch": { "status": "COMPLETED", "output": { "status": 200, "body": {} } } },
  "execution": { "id": "...", "workflowId": "...", "versionNumber": 3 }
}
```

## Events: transactional outbox

Services never send to Kafka inside a business transaction:
- **Writing:** changes write an `outbox_events` row in the **same** transaction, so an event exists if and only if the change committed.
- **Relaying:** `OutboxRelay` publishes rows in order, waits for the broker acknowledgement, then marks them published. It stops a batch at the first failure so events stay in order. It retries with backoff; published rows are deleted after 7 days.
- **Transport** is chosen with `MESSAGING_BROKER`:
  - `kafka` (local default): Kafka topics, consumers with a `<topic>.DLT` dead-letter topic.
  - `sns` (AWS): one SNS topic per logical topic; consumers read from SQS queues subscribed to it (raw message delivery), with an SQS dead-letter queue after 5 failed receives.
  - `none`: events wait in the table and are published once a broker is configured.

Every message is an `EventEnvelope`: `{eventId, eventType, schemaVersion, aggregateType, aggregateId, occurredAt, payload}`. The message also carries `eventType` and `eventId` headers. Payloads are parsed by hand from strings, so no class names from the wire are ever deserialised.

| Topic (Kafka name; SNS topic `workflow-platform-<name with dashes>`) | Events |
| --- | --- |
| `workflow.lifecycle.events` | WorkflowCreated, WorkflowVersionPublished, WorkflowActivated, WorkflowDeactivated, WorkflowArchived |
| `execution.lifecycle.events` | ExecutionStarted, StepCompleted, StepFailed, ApprovalRequested, ExecutionCompleted, ExecutionFailed, ExecutionCancelled, ExecutionTimedOut |

**Stats consumer:** workflow-service consumes execution events to maintain run statistics. It's idempotent through `processed_events`, and tolerant of out-of-order delivery (SNS/SQS standard queues don't guarantee order): a status is only replaced by a newer event. A failing message is retried, then dead-lettered (`<topic>.DLT` on Kafka, the `-dlq` queue on SQS).

## Data

Both services share one PostgreSQL database (as deployed on Neon and RDS). Each owns its tables and its Flyway history:

- **workflow-service:** `flyway_schema_history`, `workflows`, `workflow_versions`, `workflow_steps`.
- **execution-service:** `execution_flyway_schema_history`, `workflow_executions`, `step_executions`, `execution_events`.
- **Shared:** `outbox_events` and `processed_events`, partitioned by `source` / `consumer`.

Splitting into one schema per service is a straightforward next step, once existing data can be moved.

## Cross-cutting

| Concern | Implementation |
| --- | --- |
| Errors | RFC 9457 `application/problem+json` with a stable `code`, field `errors[]`, `requestId`, `traceId`. Unexpected errors never leak internals. |
| Concurrency | `@Version` on every aggregate, exposed as `ETag`; `If-Match` gives 412 on stale writes. Engine state changes take row locks in a fixed order (run, then step). |
| Idempotency | `Idempotency-Key` on run start; outbox `eventId` + `processed_events` on consumption. |
| Security | Optional OAuth2/JWT with scopes or roles ([security](../security.md)); SSRF guard on outbound HTTP; sandboxed expressions. |
| Observability | Micrometer → `/actuator/prometheus`, OpenTelemetry tracing (OTLP when configured), request/trace IDs in logs, JSON (ECS) logs in prod, liveness/readiness probes. |
| Resilience | Resilience4j retry and circuit breaker on the workflow-service client; timeouts on every outbound call; graceful shutdown. |
