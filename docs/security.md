# Security

## Authentication and authorization

Both services are OAuth2 resource servers. Any OIDC provider works: Keycloak, Auth0, Okta,
Entra ID or Cognito. Security is **off by default** so existing deployments keep working;
startup logs a warning while it is off.

| Variable | Purpose |
| --- | --- |
| `SECURITY_ENABLED=true` | Require a valid JWT on every API call. |
| `JWT_ISSUER_URI` | The provider's issuer, e.g. `https://login.example.com/realms/workflow`. Tokens from other issuers are rejected. |
| `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_JWK_SET_URI` | Optional: fetch signing keys from a different (e.g. internal) address. |
| `JWT_ROLES_CLAIM` | Optional dotted path to a roles claim, e.g. `realm_access.roles` (Keycloak) or `cognito:groups`. Roles named like scopes grant them per user. |
| `CORS_ALLOWED_ORIGINS` | Browser origins allowed to call the APIs directly. Not needed behind the UI proxy. |

### Permissions

| Scope / role | Allows |
| --- | --- |
| `workflows:read` | View workflows and versions |
| `workflows:write` | Create, edit, validate, publish, activate, deactivate |
| `executions:read` | View runs, timelines, the approvals inbox |
| `executions:write` | Start, cancel, retry runs |
| `approvals:decide` | Approve or reject. Named `assignees` on a step must match the caller's `preferred_username`. |
| `admin` | Everything, plus archiving and `/actuator/*` metrics |

- **Always public:** health probes, `/actuator/info` and the API docs.
- **Service to service:** when execution-service fetches a definition, it forwards the caller's token, so the internal endpoint enforces the same identity.
- **Recorded identity:** user names in audit fields (`createdBy`, `initiatedBy`, `decidedBy`, timeline actors) always come from the token, never from request bodies.

### The UI

Set `AUTH_ENABLED=true`, `OIDC_AUTHORITY` and `OIDC_CLIENT_ID` on the UI container. It signs in
with Authorization Code + PKCE (oidc-client-ts) and keeps tokens in `sessionStorage`. The
provider must allow the redirect URI `https://<ui-host>/auth/callback`.

### Local Keycloak

`make up-auth` starts Keycloak (<http://localhost:8180>, admin console `admin`/`admin`). It
imports [the realm](../infrastructure/keycloak/workflow-realm.json) with these users:

| User / password | Roles |
| --- | --- |
| `admin` / `admin` | everything |
| `author` / `author` | workflows read/write, executions read/write |
| `approver` / `approver` | read access + approvals:decide |

For scripts, get a token from the dev-only `workflow-cli` client:

```bash
TOKEN=$(curl -s -d grant_type=password -d client_id=workflow-cli -d username=admin -d password=admin \
  http://localhost:8180/realms/workflow/protocol/openid-connect/token | jq -r .access_token)
TOKEN=$TOKEN scripts/smoke-test.sh
```

## Protections built into the engine

| Risk | Protection |
| --- | --- |
| SSRF through HTTP/webhook steps | `EgressGuard`, with an explicit allow-list (`ENGINE_HTTP_ALLOWED_HOSTS`). It blocks: <ul><li>schemes other than http/https;</li><li>credentials in URLs;</li><li>loopback, private, link-local (incl. 169.254.169.254), CGNAT and IPv6 ULA destinations.</li></ul> Redirects are never followed. Response size is capped at 1 MB, and every call has a timeout. |
| Code execution through conditions | SpEL with `SimpleEvaluationContext` and a read-only map accessor: no method calls, constructors, type references or bean access. Expressions are limited to 500 characters. (Covered by `ConditionEvaluatorTest`.) |
| Unsafe Kafka deserialisation | Messages are read as strings and parsed into known records. No type information from the wire is used. |
| Duplicate side effects | Idempotency keys on run start and on outbound HTTP calls; deduplicated event consumption. |
| Lost updates | ETag / If-Match and optimistic locking on every aggregate. |
| Information leaks | Problem responses never include stack traces or SQL. The UI proxy blocks `/internal/**` and `/actuator/**` (except health). |
| Containers | Non-root users. No secrets in images. The JVM runs as PID 1 for clean shutdown. On AWS, IMDSv2 is required. The hop limit is 2 so the service containers can use the instance role for SNS/SQS; the role only allows this project's topics, queue, parameters and logs, and workflow HTTP steps can't reach the metadata endpoint because the egress guard blocks link-local addresses. |
| Supply chain | Dependabot for Maven, npm, Actions, Docker and Terraform. ECR scan-on-push. |

## Secrets

- **Local:** `.env` (git-ignored). The defaults are for development only.
- **AWS:** passwords live in SSM Parameter Store as `SecureString` and are read by the instance at boot. GitHub holds only `APP_PASSWORD`, `NOTIFY_EMAIL`, `ALLOWED_CIDRS` and the role ARN, as environment secrets. AWS access uses short-lived OIDC credentials.
- **Terraform state** contains the generated database password. It's stored in a private, encrypted, versioned S3 bucket that denies non-TLS access.

## Reporting a vulnerability

Please open a private security advisory on GitHub rather than a public issue.
