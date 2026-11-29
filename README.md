# Enterprise Workflow Automation Platform

Design workflows in the browser, publish them as immutable versions, and run them on a durable
execution engine. Steps can call APIs, wait for human approval, branch on data, pause and send
notifications, with retries, timeouts and a full audit trail.

**Stack:** Java 21 · Spring Boot 3.5 · PostgreSQL · Kafka or AWS SNS/SQS · React 19 + Mantine ·
Docker · Terraform · GitHub Actions · AWS

[![CI](https://github.com/SAHILDAS/enterprise-workflow-automation-platform/actions/workflows/ci.yml/badge.svg)](https://github.com/SAHILDAS/enterprise-workflow-automation-platform/actions/workflows/ci.yml)

---

## What it does

- **Author** workflows from five step types (HTTP, approval, condition, delay, notification) in a visual editor. Steps pass data to each other with `{{templates}}`.
- **Version** safely. You edit a draft, the server validates it (graph, references, config), and you publish it as an immutable version. Each run keeps the exact definition it started with.
- **Run** reliably. The engine schedules steps from a PostgreSQL work queue (`FOR UPDATE SKIP LOCKED`), so it:
  - survives restarts and scales horizontally;
  - retries with exponential backoff;
  - recovers steps from crashed workers;
  - times out stuck runs;
  - supports cancel and resume-from-failure.
- **Approve** from an inbox. Approval steps can name assignees, expire automatically, and fail or continue on rejection.
- **Audit** everything: a timeline per run, who did what (from the token, never the request body), and run statistics per workflow.

## Engineering highlights

| Area | Approach |
| --- | --- |
| Consistency | Transactional outbox for events, idempotent consumers, a dead-letter topic, idempotency keys on run start and outbound calls, ETag/If-Match optimistic locking |
| Security | Optional OAuth2/JWT (any OIDC provider) with scopes or roles, an SSRF guard on outbound HTTP, a sandboxed expression language, non-root containers |
| API quality | RFC 9457 problem responses with stable error codes, pagination, OpenAPI/Swagger |
| Observability | Prometheus metrics, OpenTelemetry tracing, request/trace IDs in logs and errors, health probes |
| Testing | 71 backend tests (Testcontainers PostgreSQL + Kafka, WireMock), 18 frontend tests, an end-to-end smoke test |
| Delivery | CI for backend, frontend, Terraform, shell and images; Dependabot; one-command local stack; AWS deploy, stop, start and destroy from GitHub |

## Quick start

Requires Docker.

```bash
git clone https://github.com/SAHILDAS/enterprise-workflow-automation-platform.git
cd enterprise-workflow-automation-platform
make up        # builds and starts everything
make smoke     # creates, publishes and runs a workflow end to end
```

Open <http://localhost:8080>. The APIs are at <http://localhost:8081/swagger-ui> and
<http://localhost:8082/swagger-ui>. Run `make up-auth` for the same stack with Keycloak sign-in,
or `make help` for every command.

## Architecture

```text
 Browser ── ui (React, nginx) ──┬── /workflow-api ──> workflow-service   definitions, versions, publishing
                                └── /execution-api ─> execution-service  engine, approvals, audit
                                                           │  fetches the version snapshot at run start
         PostgreSQL <── both services (own tables) ────────┘
         outbox_events ──relay──> Kafka (local) | SNS → SQS (AWS) ──> run statistics
```

Details: [architecture](docs/architecture/overview.md) · [step types](docs/architecture/step-types.md) ·
[API](docs/api/README.md).

## Deploy to AWS (free tier, Mumbai)

After a one-time `make aws-bootstrap`, everything runs from the GitHub **Actions** tab on
`main`: **deploy**, **stop**, **start**, **status**, **email-url**, **destroy**.

- **Size:** a `t3.micro` instance and a `db.t3.micro` database, with a US$1 budget alert.
- **Events:** SNS topics and SQS queues replace Kafka; both have an always-free allowance.
- **Getting the link:** the site's address is emailed to you and never appears in the public logs.
- **Access:** the site is served over HTTPS and protected by a password, optionally limited to your IP.

Full guide: [docs/deployment/aws-free-tier.md](docs/deployment/aws-free-tier.md).

## Documentation

| | |
| --- | --- |
| [Local development](docs/development/local-development.md) | run, debug and test |
| [Security](docs/security.md) | auth setup, permissions, protections |
| [Runbook](docs/operations/runbook.md) | metrics, common incidents, scaling |
| [Configuration](docs/deployment/environment-variables.md) | every environment variable |
| [Upgrade notes](docs/migration-notes.md) | changes from the first release |

## Repository layout

```text
libs/workflow-contracts      shared definition and event types
libs/platform-common         errors, security, outbox, Kafka, OpenAPI
services/workflow-service    :8081
services/execution-service   :8082
frontend                     web console
infrastructure/docker        local docker-compose      infrastructure/keycloak   local IdP
infrastructure/aws           Terraform + lifecycle scripts for AWS
.github/workflows            CI and the AWS environment workflow
```

## License

[MIT](LICENSE)
