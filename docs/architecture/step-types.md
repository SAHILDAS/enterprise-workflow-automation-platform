# Step types

A workflow version is a list of steps. The **first step is the entry point**. Each step has:

| Field | Meaning |
| --- | --- |
| `key` | Unique in the version: `a-z`, `0-9`, `_`, `-`, starting with a letter. Used by `next`, branches and templates. |
| `name` | Shown in the UI. |
| `type` | `HTTP`, `DELAY`, `APPROVAL`, `NOTIFICATION` or `CONDITION`. |
| `config` | Type-specific settings (below). |
| `next` | Key of the following step; omitted or `null` ends the run. For `CONDITION` it is the "otherwise" target. |
| `retryPolicy` | `{maxAttempts, initialDelayMs, multiplier, maxDelayMs}`. Defaults: HTTP and NOTIFICATION `3 / 1000 / 2.0 / 60000`; other types run once. Limits: attempts ≤ 10, delays ≤ 1 h. |
| `timeoutSeconds` | Per attempt, 1–300 (HTTP and NOTIFICATION; default 30). |

## Templates

String values in `config` can contain `{{path}}` placeholders, resolved from the run context
when the step runs:

| Placeholder | Value |
| --- | --- |
| `{{input.orderId}}` | a field of the run's input |
| `{{steps.fetch.output.body.id}}` | output of an earlier step (`fetch`) |
| `{{steps.fetch.output.body.items.0.sku}}` | array element by index |
| `{{execution.id}}` | the run's id |

- **Whole value:** a string that is exactly one placeholder takes the value's JSON type. `"amount": "{{input.amount}}"` sends a number, and `"{{input.customer}}"` embeds the whole object.
- **Inside text:** placeholders in longer text are inserted as text.
- **Missing values:** a placeholder that points at nothing **fails the step** with a clear message rather than sending an empty value.

## HTTP

Calls an API.

```json
{
  "method": "POST",
  "url": "https://api.example.com/orders/{{input.orderId}}/confirm",
  "headers": { "Authorization": "Bearer {{input.token}}" },
  "body": { "orderId": "{{input.orderId}}", "note": "Approved by workflow" },
  "successStatuses": [200, 201, 202]
}
```

- **Config fields:**
  - `method`: GET (default), POST, PUT, PATCH or DELETE.
  - `body`: a JSON value is sent as `application/json`; a plain string as text.
  - `successStatuses`: defaults to any 2xx.
- **Output:** `{status, body}`. A JSON response body is parsed so later steps can read fields from it. Responses over 1 MB fail the step.
- **Retries:** timeouts, network errors, 429 and 5xx are retried. Other statuses fail immediately.
- **Headers:**
  - Every attempt sends `Idempotency-Key: {executionId}:{stepKey}:{attempt}`.
  - The engine controls `Host`, `Content-Length`, `Connection` and similar headers; they can't be overridden.
- **Safety:**
  - Only `http` and `https` are allowed. Redirects are not followed, and credentials in the URL are refused.
  - Addresses that resolve to **loopback, private, link-local** (including the cloud metadata service 169.254.169.254), **CGNAT** or **unique-local IPv6** ranges are blocked.
  - To allow an internal host, list it in `ENGINE_HTTP_ALLOWED_HOSTS`; `ENGINE_HTTP_ALLOW_PRIVATE_NETWORKS=true` disables the check.

## DELAY

```json
{ "duration": "PT10M" }
```

ISO-8601 duration, up to 30 days (`PT30S`, `PT2H`, `P1D`). The wake-up time is stored, so
delays survive restarts. Output: `{wokeAt}`.

## APPROVAL

Pauses the run until someone decides.

```json
{
  "assignees": ["manager", "finance-lead"],
  "instructions": "Approve orders above 1000.",
  "expiresAfter": "P2D",
  "onExpiry": "REJECT",
  "rejectAction": "FAIL"
}
```

| Field | Meaning |
| --- | --- |
| `assignees` | User names (the token's `preferred_username`) allowed to decide. Empty means anyone with `approvals:decide`. Enforced when security is enabled; admins can always decide. |
| `expiresAfter` | Optional. When it passes, `onExpiry` (`APPROVE` or `REJECT`, default `REJECT`) is applied automatically. |
| `rejectAction` | `FAIL` (default) fails the run; `CONTINUE` goes on to `next` with `decision: "REJECTED"` in the output, so a later CONDITION can branch on it. |

- **Deciding:** use the Approvals page, or `POST /api/v1/executions/{id}/steps/{key}/approve|reject` with an optional `{"comment": "..."}`.
- **Output:** `{decision, decidedBy, comment, decidedAt}`.

## NOTIFICATION

```json
{ "channel": "WEBHOOK", "url": "https://hooks.example.com/T000/B000/XXX", "message": "Order {{input.orderId}} approved" }
```

- **`LOG`** (default) writes the message to the service log.
- **`WEBHOOK`** POSTs `{executionId, workflowId, stepKey, message, text}` as JSON. The `text` field makes it work with Slack-style incoming webhooks. It's subject to the same safety rules and retries as HTTP.

## CONDITION

Chooses the next step. Branches are evaluated in order, and the first true one wins; if none
match, the run continues at `next`.

```json
{
  "key": "check-amount",
  "type": "CONDITION",
  "branches": [
    { "when": "input.amount > 10000", "next": "director-approval" },
    { "when": "input.amount > 1000 and input.country == 'IN'", "next": "manager-approval" }
  ],
  "next": "auto-approve"
}
```

- **Syntax:** expressions read the run context with dot paths and support the following:
  - comparisons: `==`, `!=`, `<`, `>`, `<=`, `>=`;
  - logic: `and`, `or`, `!`;
  - arithmetic;
  - string and number literals;
  - list indexes: `input.tags[0]`;
  - null-safe access: `input.customer?.tier`.
- **Missing values** read as `null`.
- **Sandbox:** expressions **cannot** call methods, create objects, or reference types or beans.
- **Output:** `{matchedBranch, next}`, where `matchedBranch` is `-1` for the "otherwise" route.

## Complete example

```json
{
  "changeNote": "Order approval",
  "steps": [
    { "key": "fetch", "name": "Fetch order", "type": "HTTP",
      "config": { "url": "https://api.example.com/orders/{{input.orderId}}" },
      "retryPolicy": { "maxAttempts": 5 }, "next": "check" },
    { "key": "check", "name": "Large order?", "type": "CONDITION",
      "branches": [{ "when": "steps.fetch.output.body.total > 1000", "next": "approve" }],
      "next": "notify" },
    { "key": "approve", "name": "Manager approval", "type": "APPROVAL",
      "config": { "assignees": ["manager"], "expiresAfter": "P2D" }, "next": "notify" },
    { "key": "notify", "name": "Tell the team", "type": "NOTIFICATION",
      "config": { "channel": "LOG", "message": "Order {{input.orderId}} processed" } }
  ]
}
```
