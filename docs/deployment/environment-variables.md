# Environment variables

All settings have local-development defaults; production overrides come from the `prod`
profile (`SPRING_PROFILES_ACTIVE=prod`) and these variables.

## Both services

| Variable | Default (local) | Prod | Purpose |
| --- | --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | – | `prod` | JSON logs, 10 % trace sampling, no DB defaults |
| `DATABASE_URL` | `jdbc:postgresql://localhost:5433/workflow_db` | **required** | JDBC URL (add `?sslmode=require` for Neon/RDS) |
| `DATABASE_USERNAME` / `DATABASE_PASSWORD` | `workflow_user` / `workflow_password` | **required** | |
| `DB_POOL_SIZE` | `10` | | Hikari maximum pool size |
| `PORT` or `SERVER_PORT` | 8081 / 8082 | | HTTP port (`PORT` wins; Render sets it) |
| `MESSAGING_BROKER` | `kafka` | `none` | `kafka`, `sns` (AWS SNS topics + SQS queues) or `none` (events stay in the outbox) |
| `SNS_TOPIC_ARN_PREFIX` | – | | `sns` only: topic ARN = prefix + topic name with dashes, e.g. `arn:aws:sns:ap-south-1:123456789012:workflow-platform-` |
| `SQS_STATS_QUEUE_URL` | – | | `sns` only, workflow-service: queue subscribed to the execution events topic |
| `AWS_REGION` | – | | `sns` only: region of the topics and queues; credentials come from the default AWS chain (instance role) |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | | |
| `SECURITY_ENABLED` | `false` | `false` | Require JWTs ([security](../security.md)) |
| `JWT_ISSUER_URI` | – | | OIDC issuer (required if security is on) |
| `JWT_ROLES_CLAIM` | – | | e.g. `realm_access.roles` |
| `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_JWK_SET_URI` | – | | Fetch keys from another address |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | empty | Comma-separated origins |
| `API_DOCS_ENABLED` | `true` | `true` | Swagger UI and `/api-docs` |
| `TRACING_SAMPLING_PROBABILITY` | `1.0` | `0.1` | |
| `MANAGEMENT_OTLP_TRACING_ENDPOINT` | – | | OTLP/HTTP traces endpoint; export is off when unset |
| `LOG_FORMAT` | text | `ecs` | Structured console format (`ecs`, `logstash`, `gelf`) |
| `JAVA_OPTS` | `-XX:MaxRAMPercentage=75 …` | | JVM flags (container images) |

## Execution service only

| Variable | Default | Purpose |
| --- | --- | --- |
| `WORKFLOW_SERVICE_URL` | `http://localhost:8081` (**required** in prod) | Where definitions are fetched from |
| `ENGINE_ENABLED` | `true` | Run the step scheduler on this instance |
| `ENGINE_POLL_INTERVAL` | `1s` | How often due steps are claimed |
| `ENGINE_MAX_CONCURRENCY` | `32` | Steps executing at once per instance |
| `ENGINE_EXECUTION_TIMEOUT` | `P7D` | Runs still active after this are TIMED_OUT |
| `ENGINE_HTTP_ALLOWED_HOSTS` | – | Hosts HTTP/webhook steps may call even if they resolve to private addresses |
| `ENGINE_HTTP_ALLOW_PRIVATE_NETWORKS` | `false` | Disable the SSRF guard entirely (trusted networks only) |

Other engine settings (`platform.engine.*`: batch size, lease, timeouts, response size) can be
set with Spring's relaxed binding, e.g. `PLATFORM_ENGINE_LEASE=PT10M`.

## UI container

| Variable | Default | Purpose |
| --- | --- | --- |
| `WORKFLOW_SERVICE_URL` | `http://workflow-service:8081` | Upstream for `/workflow-api` |
| `EXECUTION_SERVICE_URL` | `http://execution-service:8082` | Upstream for `/execution-api` |
| `AUTH_ENABLED` | `false` | OIDC sign-in in the browser |
| `OIDC_AUTHORITY` / `OIDC_CLIENT_ID` / `OIDC_SCOPE` | – / – / `openid profile` | Provider settings |

## Local compose (`.env`)

`POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT`, `SECURITY_ENABLED`,
`AUTH_ENABLED`; see [.env.example](../../.env.example).

## AWS

Set as GitHub environment secrets; see [AWS free tier](aws-free-tier.md#3-configure-github):
`AWS_DEPLOY_ROLE_ARN`, `NOTIFY_EMAIL`, `APP_PASSWORD`, `ALLOWED_CIDRS`.
