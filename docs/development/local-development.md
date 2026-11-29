# Local development

## Prerequisites

- Docker with Compose v2
- For working on code: Java 21 and Node 20+. Maven is not needed; use `./mvnw`.
- `make`, `curl`, `jq` (for the smoke test)

## Run everything in containers

```bash
make up          # PostgreSQL, Kafka, both services and the UI
make smoke       # end-to-end check through the UI proxy
```

| URL | What |
| --- | --- |
| <http://localhost:8080> | Web console |
| <http://localhost:8081/swagger-ui> | Workflow service API |
| <http://localhost:8082/swagger-ui> | Execution service API |
| `localhost:5433` | PostgreSQL (`workflow_user` / `workflow_password`); change the port with `POSTGRES_PORT` |
| `localhost:9092` | Kafka |

Other commands:

| Command | What it does |
| --- | --- |
| `make up-auth` | Same as `make up`, with Keycloak sign-in ([users](../security.md#local-keycloak)) |
| `docker compose -f infrastructure/docker/docker-compose.yml --profile tools up -d kafka-ui` | Kafka UI on <http://localhost:8085> |
| `make logs` | Follow service logs |
| `make down` | Stop (data is kept) |
| `make clean` | Stop and delete data |

## Work on one part in your IDE

```bash
make infra                                    # PostgreSQL + Kafka only
./mvnw -pl services/workflow-service -am spring-boot:run
./mvnw -pl services/execution-service -am spring-boot:run
cd frontend && npm install && npm run dev     # http://localhost:5173, proxies to 8081/8082
```

The defaults in each `application.yml` point at the compose infrastructure, so no environment
variables are needed.

## Tests

| Command | What runs |
| --- | --- |
| `./mvnw verify` | Unit tests (Surefire, `*Test`) plus integration tests (Failsafe, `*IT`) against real PostgreSQL and Kafka via Testcontainers (Docker required). JaCoCo reports go to `*/target/site/jacoco`. |
| `./mvnw test` | Unit tests only, no Docker |
| `cd frontend && npm test` | Vitest + Testing Library |
| `npm run lint && npm run typecheck` | Static checks |
| `make test` | Everything |

Notable integration tests:

| Test | Proves |
| --- | --- |
| `WorkflowAuthoringIT` | create → define → validate → publish → activate → snapshot; ETags; problem responses |
| `MigrationUpgradeIT` (both services) | migrations upgrade databases created by the original schema, including legacy rows |
| `KafkaEventsIT` | outbox relay to Kafka, deduplicated stats consumer, dead-lettering |
| `ExecutionEngineIT` | HTTP → condition → approval → delay → notification runs; retries; cancel; idempotency; SSRF block; lease recovery |
| `ConcurrentClaimIT` | four competing workers never run the same step twice |
| `SecurityIT` | JWT scopes, public endpoints, identity from token |

## Project layout

```text
libs/workflow-contracts     shared DTOs and events
libs/platform-common        errors, security, outbox, Kafka, OpenAPI (auto-configuration)
services/workflow-service   definitions API          :8081
services/execution-service  execution engine API     :8082
frontend                    React console (nginx in production)
infrastructure/docker       docker-compose for local use
infrastructure/keycloak     local identity provider realm
infrastructure/aws          AWS free-tier deployment (Terraform + scripts)
scripts/smoke-test.sh       end-to-end check for any environment
```

## Adding a step type

1. Add the value to `StepType` in `workflow-contracts`.
2. Add config validation in `DefinitionValidator` (workflow-service).
3. Implement `StepHandler` in `executionservice/engine/handlers`. The engine refuses to start if a type has no handler.
4. Add the form fields in `frontend/src/components/StepEditor.tsx` and an entry in `STEP_TYPES`.
5. Document it in [step types](../architecture/step-types.md).
