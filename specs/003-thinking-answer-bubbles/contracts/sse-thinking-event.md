# SSE Contract Delta: the `thinking` event

**Feature**: [../spec.md](../spec.md) | **Plan**: [../plan.md](../plan.md) |
**Base contract**: [001 sse-events.md](../../001-tech-support-chat/contracts/sse-events.md)

This file describes only what feature 003 changes in the `POST /api/chat` event stream. Before
implementation, the changes below MUST be merged into the base contract
`specs/001-tech-support-chat/contracts/sse-events.md`, and `001-prd.md` Section 8 MUST mention the event
(FR-030, Constitution V). After that merge, the base contract is the source of truth.

The request body, the HTTP status codes, the `token`, `done`, and `error` events, the error codes, and the
`DELETE` endpoint are **unchanged**.

## Grammar (replaces the base grammar)

```text
stream       = *( thinking / token ) ( done / error )
thinking     = "event: thinking\n" "data: " JSON-string "\n\n"
token        = "event: token\n"    "data: " JSON-string "\n\n"
done         = "event: done\n"     "data: {}\n\n"
error        = "event: error\n"    "data: " error-object "\n\n"
error-object = { "code": ChatErrorCode, "message": string }
```

The space after each field colon is optional (SSE specification). The server writes `event:thinking`
with no space, and clients accept both forms (see the base contract).

## `thinking`

- `data` is a **JSON string**, encoded exactly like `token`, for example `"Checking whether 429 is a quota or a burst limit.\n"`.
- It carries the model's reasoning for the current reply. It is **not** part of the answer.
  - The server never puts thinking text in a `token` event, and never puts answer text in a
    `thinking` event (FR-002).
  - The client concatenates `thinking` data in arrival order into a separate thinking buffer, and
    never into the answer.
  - The client renders thinking as plain text. It is never interpreted as Markdown or HTML.
- Chunks may be any length and are never empty.

### Ordering

1. `thinking` events MAY appear before the first `token`, between `token` events, or not at all.
2. No `thinking` event follows the terminal `done` or `error` event.
3. Exactly one terminal event still ends every stream. A stream with `thinking` events but no `token`
   events may still end with `done` (the reply had no answer text). Clients treat such a reply
   as interrupted and offer Retry.

### When it is absent

- With `support.reply.thinking.enabled=false`, the stream contains **no** `thinking` events. The
  stream is then byte-for-byte the 001 grammar `*token (done / error)`.
- With thinking enabled, a reply for which the model produced no reasoning also has no `thinking` events.

### Timing

- The first visible event, `thinking` or `token`, must arrive within the 30-second first-output
  limit. The 60-second overall deadline covers thinking and answer together. Either breach ends the
  stream with `error` and code `TIMEOUT` (unchanged message).
- A provider failure before any event is still an HTTP 503 with an `ApiError` body. A failure after
  a `thinking` event is an in-stream `error` event, because the response has started.

## Server rules (additions)

1. Thinking text is never written to conversation memory, never sent back to the model, and never
   logged. Memory for a completed turn holds the customer message and the answer text only.
2. A failed, timed-out, or cancelled turn leaves memory unchanged, with or without thinking.
3. The guardrails of the system prompt apply to thinking as well as to the answer.

## Client rules (additions)

1. Clients built before this feature ignore `thinking` under the existing rule "ignore unknown
   event names", and still render the complete answer from `token` events (FR-003, SC-011).
2. A `thinking` event must not change the answer text, the reply status, or the retry rules. Only
   `token`, `done`, and `error` do that.
3. Malformed `thinking` data, meaning data that is not a JSON string, is ignored like malformed `token` data.

## Examples

Thinking, then the answer:

```text
event: thinking
data: "The customer sees 429s. "

event: thinking
data: "Explain the limit and suggest backoff."

event: token
data: "A 429 means "

event: token
data: "you hit a rate limit."

event: done
data: {}

```

A failure while thinking streams (the UI shows "Stopped" on the thinking bubble, and the error with Retry on the answer):

```text
event: thinking
data: "Checking the timeout"

event: error
data: {"code":"TIMEOUT","message":"The reply took too long. Please try again."}

```

Thinking switched off (identical to 001):

```text
event: token
data: "A 429 means you hit a rate limit."

event: done
data: {}

```

## Required edits to the base documents

| Document | Edit |
|----------|------|
| `specs/001-tech-support-chat/contracts/sse-events.md` | Replace the grammar with the one above. Add a `### thinking` section (data format, ordering, absence when the switch is off). Add server rule "thinking never in memory or logs". Add the client rule that `thinking` never changes answer text or status. Add the first example. |
| `specs/001-tech-support-chat/contracts/chat-api.openapi.yaml` | In the `200` description, change "Events are `token`, then either `done` or `error`" to "Events are `thinking` and `token` (interleaved), then either `done` or `error`". |
| `001-prd.md` Section 8 | Below the table, add: "The SSE stream carries `token` (answer text), `thinking` (the model's reasoning, shown in a separate bubble, never stored in memory, sent only when `support.reply.thinking.enabled=true`), and a terminal `done` or `error`. See `specs/001-tech-support-chat/contracts/sse-events.md`." |
| `CLAUDE.md` (Planned architecture) | Mention the `thinking` SSE event, the separate collapsible thinking bubble, that thinking is excluded from chat memory (the service writes memory after completion; no `MessageChatMemoryAdvisor`), and the `support.reply.thinking.enabled` and `support.reply.thinking.mode` properties. |
