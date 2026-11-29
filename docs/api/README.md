# API reference

Interactive documentation: **Swagger UI** at `/swagger-ui` and the OpenAPI document at
`/api-docs` on each service (locally <http://localhost:8081/swagger-ui> and
<http://localhost:8082/swagger-ui>). Through the UI proxy, prefix paths with `/workflow-api`
or `/execution-api`.

## Conventions

| Topic | Rule |
| --- | --- |
| Base path | `/api/v1` |
| Errors | `application/problem+json` (RFC 9457) with `code` (stable, machine-readable), `detail`, `requestId`, `traceId`, and `errors: [{field, message}]` for validation. |
| Lists | `?page=0&size=20&sort=field,desc`; max `size` 100. Response: `{content, page, size, totalElements, totalPages}`. |
| Concurrency | Single resources return an `ETag`. Send it back as `If-Match` on writes; a stale value gives **412**. Concurrent writes without `If-Match` still can't overwrite each other: the second gets **409** `concurrent-modification`. |
| Idempotency | `POST /executions` accepts `Idempotency-Key`. Repeating a key returns the original run with **200** (instead of **201**). Reusing a key for another workflow gives **409** `idempotency-key-reused`. |
| Tracing | Send `X-Request-Id` to correlate; every response echoes one. |
| Auth | When `SECURITY_ENABLED=true`: `Authorization: Bearer <JWT>` with the scopes below. |

## Workflow service

| Method & path | Scope | Purpose |
| --- | --- | --- |
| `POST /workflows` | workflows:write | Create (status DRAFT, with draft version 1) |
| `GET /workflows?status=&q=` | workflows:read | List / search |
| `GET /workflows/{id}` | workflows:read | Get (with ETag and run statistics) |
| `PUT /workflows/{id}` | workflows:write | Rename / describe |
| `POST /workflows/{id}/activate?version=` | workflows:write | Run this published version (default: latest published) |
| `POST /workflows/{id}/deactivate` | workflows:write | Stop new runs |
| `POST /workflows/{id}/archive` | admin | Permanent |
| `GET /workflows/{id}/versions` | workflows:read | Versions, newest first |
| `POST /workflows/{id}/versions` | workflows:write | New draft (`{cloneFrom?, changeNote?}`) |
| `GET /workflows/{id}/versions/{n}` | workflows:read | Version with steps |
| `PUT /workflows/{id}/versions/{n}/definition` | workflows:write | Replace a draft's steps (`{changeNote?, steps: [...]}`) |
| `POST /workflows/{id}/versions/{n}/validate` | workflows:write | `{valid, errors}` |
| `POST /workflows/{id}/versions/{n}/publish` | workflows:write | `{activate?: bool}`; **422** `invalid-definition` with `errors` if invalid |
| `GET /internal/v1/workflows/{id}/snapshot?version=` | workflows:read or executions:write | Used by execution-service; **409** if the workflow isn't ACTIVE. Not reachable through the public proxy. |

## Execution service

| Method & path | Scope | Purpose |
| --- | --- | --- |
| `POST /executions` | executions:write | Start: `{workflowId, version?, input?}` (input must be a JSON object, ≤ 256 KB) |
| `GET /executions?workflowId=&status=&initiatedBy=` | executions:read | List, newest first |
| `GET /executions/{id}` | executions:read | Run with all step executions |
| `GET /executions/{id}/timeline` | executions:read | Audit trail |
| `POST /executions/{id}/cancel` | executions:write | `{comment?}` |
| `POST /executions/{id}/retry` | executions:write | Resume a FAILED/TIMED_OUT run at the failed step |
| `POST /executions/{id}/steps/{key}/approve` | approvals:decide | `{comment?}` |
| `POST /executions/{id}/steps/{key}/reject` | approvals:decide | `{comment?}` |
| `GET /approvals?assignee=` | approvals:decide or executions:read | Pending approvals, oldest first; `assignee=me` for the caller |

## Example session

```bash
WF=http://localhost:8081/api/v1
EX=http://localhost:8082/api/v1

id=$(curl -s $WF/workflows -H 'Content-Type: application/json' -d '{"name":"Hello"}' | jq -r .id)

curl -s -X PUT $WF/workflows/$id/versions/1/definition -H 'Content-Type: application/json' -d '{
  "steps": [{"key":"hi","name":"Say hi","type":"NOTIFICATION",
             "config":{"message":"Hello {{input.name}}"}}]}' > /dev/null

curl -s -X POST $WF/workflows/$id/versions/1/publish -H 'Content-Type: application/json' -d '{"activate":true}' > /dev/null

run=$(curl -s $EX/executions -H 'Content-Type: application/json' -H "Idempotency-Key: $(uuidgen)" \
  -d "{\"workflowId\":\"$id\",\"input\":{\"name\":\"Ada\"}}" | jq -r .id)

sleep 2; curl -s $EX/executions/$run | jq '.execution | {status, output}'
# {"status": "COMPLETED", "output": {"channel": "LOG", "message": "Hello Ada"}}
```

Error example:

```json
{
  "type": "urn:problem:invalid-definition",
  "title": "Unprocessable request",
  "status": 422,
  "detail": "The workflow definition has 1 problem(s)",
  "code": "invalid-definition",
  "errors": [{ "field": "steps[0].config.url", "message": "is required" }],
  "requestId": "6f1c…",
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736"
}
```
