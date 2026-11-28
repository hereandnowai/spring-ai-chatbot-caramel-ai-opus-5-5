# Chat API Changes for Authentication

**Base contract**: [`specs/001-tech-support-chat/contracts/chat-api.openapi.yaml`](../../001-tech-support-chat/contracts/chat-api.openapi.yaml) and [`sse-events.md`](../../001-tech-support-chat/contracts/sse-events.md), including the `thinking` event added by feature 003.

**Auth contract**: [auth-api.openapi.yaml](auth-api.openapi.yaml)

**Refreshed**: 2026-11-28

This file lists only what changes in the chat contract. Everything not mentioned here is unchanged: the request body, the SSE events (`thinking`, `token`, `done`, `error`), the 4,000-character limit, the busy rule, and the provider error codes.

Constitution V requires that any contract change updates the PRD first. The first implementation task records these changes in `002-prd-user-auth.md` section 9 before any code changes (plan, Implementation order, step 0).

## Both endpoints now require a signed-in user and a CSRF header

| Call | Before | After |
|------|--------|-------|
| `POST /api/chat` | Public | Needs the session cookie and an `X-XSRF-TOKEN` header |
| `DELETE /api/chat/{conversationId}` | Public | Needs the session cookie and an `X-XSRF-TOKEN` header |

## New and changed responses

All are returned before any stream starts, as ordinary JSON responses (FR-037).

| Status | Code | When | Applies to |
|--------|------|------|-----------|
| `401` | `UNAUTHENTICATED` | No session, or the session expired or was ended. No model call, no memory change. | both |
| `403` | `CSRF_INVALID` | The CSRF header is missing or wrong. | both |
| `404` | `CONVERSATION_NOT_FOUND` | `POST`: the identifier belongs to another user. `DELETE`: the identifier belongs to another user, or is unknown. The two `DELETE` cases have identical bodies. | both |
| `429` | `RATE_LIMITED` | **Changed**: the limit (20 per minute) now applies per signed-in user, not per client address. The body and the `Retry-After` header are unchanged. | `POST` |

Check order for `POST /api/chat`:

1. session (`401`). A request with no session gets `401`, even when its CSRF header is also missing (research A-13).
2. CSRF (`403`, for a signed-in user)
3. per-user rate limit (`429`)
4. body validation (`400`)
5. ownership (`404`)
6. busy (`409`)
7. stream

## Changed behavior

- **`DELETE` of an unknown identifier** returned `204` in 001. It now returns `404`, so a user cannot tell an unknown identifier from one that belongs to someone else. The "New chat" button ignores the result, so users see no difference. Owner deletes still return `204`.
- **Ownership** is set by the first accepted `POST`. See [data-model.md](../data-model.md), Conversation ownership binding.
- **Memory** is kept per user and identifier (key `userId:conversationId`). Clients cannot observe this through the API.

## New error codes for the chat error enum

`ChatErrorCode` (backend) gains `CONVERSATION_NOT_FOUND`. The `401` and `403` bodies come from the security filter chain and use the auth codes `UNAUTHENTICATED` and `CSRF_INVALID`, in the same `ApiError` shape. The frontend `ChatErrorCode` type and the fixed messages in `errorMessages.ts` gain all three, because the chat client can receive them.

| Code | Fixed message |
|------|---------------|
| `UNAUTHENTICATED` | Your session has expired. Please sign in again. |
| `CSRF_INVALID` | Something went wrong with your request. Please try again. |
| `CONVERSATION_NOT_FOUND` | This conversation is no longer available. Please start a new chat. |

The frontend never shows the `UNAUTHENTICATED` message as a failed reply. `chatClient.ts` turns a `401` into `SessionExpiredError`, and `useChat` shows the sign-in overlay and puts the text back in the message box (FR-015).

## Error body

The shape is unchanged: `{ "code": "...", "message": "...", "retryAfterSeconds": 12 }`. The optional `fieldErrors` member is used only by the auth endpoints and is omitted from chat errors. A `401` carries no `WWW-Authenticate` header, and the API never redirects to a login page.

## SSE

No change to event names or payloads (FR-037, SC-012). A reply that started while the user was signed in finishes, or ends with the existing `error` event, even if the session ends meanwhile, because async dispatches of an already authorized request are permitted (research A-14). The next request returns `401`. `StreamingFlushTest` verifies this. If the test shows otherwise, this section must be corrected before merge.
