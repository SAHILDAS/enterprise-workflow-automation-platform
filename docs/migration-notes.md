# Upgrade notes (1.0 → engine release)

This release turns execution tracking into a real workflow engine. Database migrations upgrade
existing data automatically: `MigrationUpgradeIT` covers both services against the original
schema. A few API changes need attention.

## Breaking API changes

| Before | Now |
| --- | --- |
| `POST /executions/{id}/start`, `/complete`, `/fail` set statuses by hand | Removed. The engine runs steps itself. Use `/cancel`, `/retry`, and the approve/reject endpoints. |
| `inputPayload` / `outputPayload` were JSON **strings** | `input` / `output` are JSON **objects**. |
| `initiatedBy` was taken from the request body | It comes from the caller's token (`anonymous` when security is off). |
| `GET /workflows` and `GET /executions` returned arrays | They return pages: `{content, page, size, totalElements, totalPages}`. |
| Activate worked without any definition | A **published version** is required (409 `no-published-version`). |
| Version status `ACTIVE` | Renamed `PUBLISHED`. A new `DEPRECATED` status is added. |
| Step types `TASK`, `EVENT` | Migrated to `HTTP`, `NOTIFICATION`; new types `DELAY`, `APPROVAL`, `CONDITION`. |
| Errors: `{title, detail}` | Plus `code`, `errors[]`, `requestId`, `traceId`; new 409/412/422/503 cases. |
| Kafka: bare `WorkflowActivatedEvent` JSON | `EventEnvelope` with an `eventType` header, published from the transactional outbox. |

## Data migration details

**workflow-service:**
- Timestamps become `TIMESTAMPTZ` (existing values were UTC).
- Workflow names that differ only by case are made unique by appending `(id-prefix)` to the newer one, and a case-insensitive unique index is added.

**execution-service:**
- Existing runs are kept as **legacy**: no definition snapshot, never picked up by the engine, and they can't be retried.
- Their `PENDING` steps become `SCHEDULED` with no run time.

## Configuration changes for existing deployments (Render / Neon)

| Variable | Service | Note |
| --- | --- | --- |
| `WORKFLOW_SERVICE_URL` | execution-service | **Required in the `prod` profile**: the workflow service's base URL, e.g. `https://workflow-service-xxxx.onrender.com`. The service won't start without it. |
| `MESSAGING_BROKER` | both | Replaces the earlier `KAFKA_ENABLED` flag: `kafka`, `sns` or `none`. Defaults to `none` in `prod` (unchanged behaviour). |
| `SECURITY_ENABLED` | both | Defaults to `false`; see [security](security.md). |
| `CORS_ALLOWED_ORIGINS` | both | Set if a browser UI calls the services directly from another origin. |

**Dockerfiles** must be built with the **repository root** as context (`docker build -f
services/<name>/Dockerfile .`), since they now include the shared libraries. They use
BuildKit cache mounts.

The old `docs/infrastructure/*` guides are replaced by
[local development](development/local-development.md).
