# Data Model: Thinking and Answer Bubbles

**Feature**: [spec.md](spec.md) | **Plan**: [plan.md](plan.md) | **Research**: [research.md](research.md)

This extends [001 data-model.md](../001-tech-support-chat/data-model.md). Nothing new is persisted.
Thinking exists only in the browser for the current session (spec Key Entities). Anything not
listed here is unchanged from 001.

## Server-side state

### Conversation memory (changed: who writes it, and when)

| Aspect | 001 | 003 |
|--------|-----|-----|
| Writer | `MessageChatMemoryAdvisor` | `ChatService`, after the stream completes normally (research R-3) |
| Written on success | user message + aggregated assistant message | `UserMessage(message)` + `AssistantMessage(answer text only)` |
| Written on failure or cancel | user message written early, then removed by snapshot restore | nothing |
| Written when the answer is blank | an empty assistant message | nothing (research R-10) |
| Thinking | n/a | **never** (FR-004) |
| Key | `conversationId` | unchanged. If feature 002 lands first, its composite key is used unchanged. |
| Window | 40 messages | unchanged |

**Invariant (SC-002)**: for every conversation, the concatenation of all `AssistantMessage` texts in
memory contains no character that was emitted as a `thinking` event.

**Commit rule**: the write runs through `ConversationRegistry.commitTurn`, which skips it if
the conversation was removed (New chat) while the turn was in flight (research R-6).

### `ChatEvent` (service to controller, changed)

```text
sealed interface ChatEvent
  Token(String text)       answer text, in order          -> SSE "token"
  Thinking(String text)    reasoning text, in order       -> SSE "thinking"   (new)
  Done()                   normal end                     -> SSE "done"
  Failed(ChatFailure)      abnormal end                   -> SSE "error" (or HTTP 503 if first)
```

Rules:

- `Token.text` and `Thinking.text` are never empty.
- `Thinking` is never emitted when `support.reply.thinking.enabled=false`.
- No event follows `Done` or `Failed`.
- `Thinking` and `Token` can interleave in any order before the terminal event.

### `ReplyPartClassifier` (new, service layer)

| Implementation | Input | Output | Per-request options |
|----------------|-------|--------|---------------------|
| `NativeThoughtClassifier` (`mode=native`, default) | `Flux<ChatResponse>`; every `Generation` in `getResults()` | `isThought=true` becomes `Thinking`, otherwise `Token`. Empty text is skipped. | `includeThoughts(false)` when thinking is disabled, otherwise none |
| `TaggedThinkingClassifier` (`mode=tags`, fallback) | same; `isThought=true` parts are dropped | text inside `<thinking>…</thinking>` becomes `Thinking`, the rest becomes `Token`, via `ThinkingTagSplitter` | always `includeThoughts(false)` |

### `ThinkingTagSplitter` (new, fallback route only)

One instance per reply, created inside `Flux.defer`.

| Field | Type | Meaning |
|-------|------|---------|
| `inThinking` | boolean | Whether the text being read is inside `<thinking>` |
| `pending` | text buffer | Text held back because it could be the start of a tag |

```text
            "<thinking>"
  ANSWER  ----------------->  THINKING
     ^                            |
     +-------- "</thinking>" -----+
push(chunk): emit text up to the next complete tag to the current channel, switch at each tag,
             hold back the longest suffix that is a prefix of the awaited tag.
flush():     emit the held-back text to the current channel.
```

### Configuration (`SupportProperties`, changed)

| Property | Type | Default | Rules |
|----------|------|---------|-------|
| `support.reply.thinking.enabled` | boolean | `true` | `false`: request `includeThoughts(false)` and drop all thinking server-side (FR-005) |
| `support.reply.thinking.mode` | enum `native` / `tags` | `native` | Chooses the `ReplyPartClassifier`. An unknown value fails startup. |
| `spring.ai.google.genai.chat.include-thoughts` | boolean | `true` | Spring AI property. Set to `false` when `mode=tags`. |
| `spring.ai.google.genai.chat.max-output-tokens` | int | `2048` (was 1024) | Thinking counts toward it (research R-5) |

`thinking-budget` and `thinking-level` are deliberately unset (research R-1, R-5).

## Wire entities

### SSE events (changed)

| Event | Data | Meaning |
|-------|------|---------|
| `thinking` | JSON string | **New.** A chunk of reasoning text. Concatenate in arrival order. Not answer text. |
| `token` | JSON string | Unchanged. Never contains thinking. |
| `done` | `{}` | Unchanged |
| `error` | `{ code, message }` | Unchanged codes and messages |

Grammar and ordering: [contracts/sse-thinking-event.md](contracts/sse-thinking-event.md).
`ChatRequest`, `ApiError`, and `ChatErrorCode` are unchanged.

## Client-side state

### `ChatEvent` (frontend `types/chat.ts`, changed)

```ts
| { type: 'thinking'; text: string }   // new
| { type: 'token'; text: string }
| { type: 'done' }
| { type: 'error'; code: ChatErrorCode; message: string }
```

### `ChatMessage` (frontend, changed: new optional fields, assistant only)

| Field | Type | Rules |
|-------|------|-------|
| `content` | string | Answer text. It is Markdown source for the assistant and is rendered by `MarkdownContent`. User messages stay plain text. |
| `thinking` | string, optional | Concatenated `thinking` events. Plain text. The bubble is shown only when `thinking.trim() !== ''`. |
| `thinkingStatus` | `'streaming'` / `'done'` / `'stopped'`, optional | Undefined until the first `thinking` event |
| `thinkingStartedAt` | number (ms epoch), optional | Set at the first `thinking` event |
| `thinkingEndedAt` | number (ms epoch), optional | Set when status becomes `done`: at the first `token`, or at `done` if no token arrived |

**Thinking status transitions**:

```text
(undefined) --first thinking event--> streaming
streaming   --first token event-----> done      (thinkingEndedAt = now; bubble auto-collapses)
streaming   --done event (no token)--> done     (thinkingEndedAt = now)
streaming   --error / no terminal / abort--> stopped
done        --late thinking event----> done     (text appended only; label and expansion unchanged)
any         --retry------------------> (undefined)   (thinking and timestamps cleared with content)
```

**Assistant message transitions (001, with one addition)**:

```text
streaming --done event, content non-blank--> complete
streaming --done event, content blank------> interrupted   (new: research R-10; no error object)
streaming --error after >= 1 answer char---> interrupted
streaming --error before any answer text---> failed        (thinking text does not count as content)
streaming --abort--------------------------> interrupted
```

**Derived display values** (not stored):

- Thinking label: `'streaming'` gives "Thinking…". `'done'` gives "Thought for N second(s)" with
  `N = max(1, round((thinkingEndedAt - thinkingStartedAt) / 1000))` and "1 second" for the
  singular. `'stopped'` gives "Stopped".
- Answer body hidden: `status === 'streaming' && content === '' && thinking non-blank`
  (spec clarification 1).

### `ThinkingBubble` UI state (component-local, not in `ChatMessage`)

| Field | Initial | Rules |
|-------|---------|-------|
| `expanded` | `thinkingStatus === 'streaming'` | Toggled by the button. Auto-set to `false` when status leaves `streaming`, unless `userToggled`. |
| `userToggled` | `false` | Set on any manual toggle. Blocks later automatic collapse for this reply. |
| `pinnedToBottom` | `true` | `false` when the customer scrolls up inside the region. While `true`, new text scrolls into view. |

The component unmounts when retry clears `thinking`, so this state resets for the next attempt.

## Mapping to spec requirements

| Requirement | Where it lands |
|-------------|----------------|
| FR-001, FR-002, FR-003 | `ChatEvent.Thinking`, `ReplyPartClassifier`, SSE `thinking` event |
| FR-004, FR-029, SC-002 | Memory commit after completion, answer text only, `commitTurn` guard |
| FR-005, SC-005 | `support.reply.thinking.enabled`, `requestOptions(false)`, server-side drop |
| FR-007 to FR-015 | `ThinkingBubble`, `thinkingStatus` transitions, derived label |
| FR-016 to FR-022 | `MarkdownContent` component overrides (research R-11) |
| FR-023 to FR-026 | `useChat` transitions (research R-13) |
| FR-027 | Timeout operators on the classified stream (research R-7) |
| FR-028 | Unchanged error codes, rate-limit filter unchanged (one POST = one message) |
