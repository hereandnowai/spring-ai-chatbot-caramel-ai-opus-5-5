# SSE Event Contract: `POST /api/chat`

**Plan**: [../plan.md](../plan.md) | **OpenAPI**: [chat-api.openapi.yaml](chat-api.openapi.yaml)

A successful `POST /api/chat` returns `200` with `Content-Type: text/event-stream`. The body is a
sequence of events. Errors detected before the stream starts use HTTP status codes instead (see the
OpenAPI file). Errors after the first byte arrive as an `error` event, because the status line has
already been sent.

## Event grammar

```text
stream       = *( thinking / token ) ( done / error )
thinking     = "event: thinking\n" "data: " JSON-string "\n\n"
token        = "event: token\n"    "data: " JSON-string "\n\n"
done         = "event: done\n"     "data: {}\n\n"
error        = "event: error\n"    "data: " error-object "\n\n"
error-object = { "code": ChatErrorCode, "message": string }
```

The space after each field colon (`event: `, `data: `) is optional, as the SSE specification allows.
The server's Spring SSE encoder writes no space (`event:thinking`, `event:token`, `data:"Hello"`),
and clients MUST accept both forms. When counting frames by hand, match `^event: \?<name>$`.

Exactly one terminal event (`done` or `error`) ends every stream. After a terminal event the server
closes the connection. A stream that ends without a terminal event (a dropped connection) MUST be
treated by the client as an interruption.

## Events

### `token`

- `data` is a **JSON string**, for example `"Hello"` or `"line one\nline two"`.
- Parsing the JSON, rather than splitting on newlines, keeps newlines inside model output from
  breaking SSE framing.
- The client appends each decoded string to the assistant message, in arrival order.
- A chunk may be any length. It is not guaranteed to be a whole word.

### `thinking`

Added by feature 003 (see
[../../003-thinking-answer-bubbles/contracts/sse-thinking-event.md](../../003-thinking-answer-bubbles/contracts/sse-thinking-event.md)).

- `data` is a **JSON string**, encoded exactly like `token`, for example
  `"Checking whether 429 is a quota or a burst limit.\n"`.
- It carries the model's reasoning for the current reply. It is **not** part of the answer. The
  server never puts thinking text in a `token` event, and never puts answer text in a `thinking`
  event.
- The client concatenates `thinking` data in arrival order into a separate thinking buffer, never
  into the answer, and renders it as plain text (never as Markdown or HTML).
- Chunks may be any length and are never empty.
- Ordering: `thinking` events MAY appear before the first `token`, between `token` events, or not
  at all. No `thinking` event follows the terminal `done` or `error` event. A stream with
  `thinking` events but no `token` events may still end with `done`; the client treats that reply
  as interrupted and offers Retry.
- Absence: with `support.reply.thinking.enabled=false`, the stream contains **no** `thinking`
  events and is the grammar `*token ( done / error )`. With thinking enabled, a reply for which the
  model produced no reasoning also has no `thinking` events.
- Timing: the first visible event, `thinking` or `token`, must arrive within the 30-second
  first-output limit. The 60-second overall deadline covers thinking and answer together. A
  provider failure after a `thinking` event is an in-stream `error` event, not an HTTP 503.

### `done`

- `data` is `{}`. The reply is complete.

### `error`

- `data` is `{ "code": "...", "message": "..." }`. Codes are listed in
  [chat-api.openapi.yaml](chat-api.openapi.yaml).
- `message` is fixed, user-safe text suitable for direct display.
- Any `token` events already received stay visible and are marked incomplete (see
  [../data-model.md](../data-model.md)).

## Example

```text
event: token
data: "A 429 means "

event: token
data: "you hit a rate limit."

event: done
data: {}

```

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

Failure after partial output:

```text
event: token
data: "A 429 means "

event: error
data: {"code":"TIMEOUT","message":"The reply took too long. Please try again."}

```

## Client rules

1. Read the body with `fetch` and `response.body.getReader()`. `EventSource` cannot send a POST body.
2. Buffer partial chunks and split events on a blank line (`\n\n`). Accept `\r\n` as well.
3. Ignore unknown event names and SSE comment lines (those starting with `:`), so keep-alives and
   later additions are safe.
4. Do not retry automatically. Retry is a user action (FR-017).
5. Abort with `AbortController` on New chat and on unmount.
6. A `thinking` event never changes the answer text, the reply status, or the retry rules. Only
   `token`, `done`, and `error` do that. Malformed `thinking` data (not a JSON string) is ignored,
   like malformed `token` data. Clients built before `thinking` existed ignore it under rule 3.

## Server rules

1. Send each model chunk as soon as it arrives, with no buffering, so the first token meets the
   2-second target.
2. Never include provider error text, stack traces, request payloads, or credentials in any event.
3. Enforce the 30-second first-token timeout and the 60-second overall deadline, and report either as `TIMEOUT`.
4. On any failure, restore the conversation's memory to its state before the turn.
5. Thinking is never written to memory, never sent back to the model, and never logged. Memory for
   a completed turn holds the customer message and the answer text only. A failed, timed-out, or
   cancelled turn leaves memory unchanged, with or without thinking. The system prompt's guardrails
   apply to thinking as well as to the answer.
