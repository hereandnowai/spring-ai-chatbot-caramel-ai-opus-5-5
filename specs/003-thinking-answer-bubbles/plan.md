# Implementation Plan: Thinking and Answer Bubbles

**Branch**: `003-thinking-answer-bubbles` | **Date**: 2026-11-28 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/003-thinking-answer-bubbles/spec.md`

## Summary

Stream the model's reasoning as its own `thinking` SSE event, show it in a separate, collapsible,
accessible thinking bubble above the answer, keep it out of conversation memory, and gate it with
`support.reply.thinking.enabled` (default `true`). Assistant answers are rendered as safe
Markdown (`react-markdown` + `remark-gfm`, no raw HTML) with copyable code blocks.

Technical approach, with the reasoning in [research.md](research.md):

- **Spike R-1 decided the route: native thoughts.** `gemma-4-26b-a4b-it` returns parts marked
  `isThought=true` through the Spring AI 2.0.1 Google GenAI starter. It does so **even when
  `includeThoughts=false` or unset**, so the server drops thoughts itself when the switch is off.
  This also means today's 001 build leaks thoughts into answers, and this feature fixes that.
  `thinkingBudget` is rejected with HTTP 400 and is not used. `max-output-tokens=1024` truncated
  answers (`MAX_TOKENS`), so it becomes `2048`.
- `ChatService` moves from `.stream().content()` to `.stream().chatResponse()`, iterates
  `getResults()`, and routes every `Generation` through a `ReplyPartClassifier`.
  `NativeThoughtClassifier` is the default. `TaggedThinkingClassifier` with `ThinkingTagSplitter` is the
  property-selected fallback (`support.reply.thinking.mode=native|tags`).
- `MessageChatMemoryAdvisor` is removed. The service reads history, passes it with
  `.messages(history)`, and writes `[UserMessage, AssistantMessage(answer only)]` after a normal
  completion. Failed and cancelled turns write nothing, so `restoreMemory` is deleted. A registry
  guard stops a late commit from undoing New chat (R-6).
- The 001 first-output timeout and the overall deadline stay as they are, applied to the classified
  stream, so the first thinking *or* answer text satisfies the first-output limit.
- Frontend: a new `thinking` event in the parser, thinking state in `useChat`, new
  `ThinkingBubble` and `MarkdownContent` components, and `MessageBubble` composing them.
- **Contract first**: the 001 SSE contract, the OpenAPI description, `001-prd.md` Section 8, and
  `CLAUDE.md` are updated before code (FR-030). The delta is in
  [contracts/sse-thinking-event.md](contracts/sse-thinking-event.md).

## Technical Context

**Language/Version**: Java 21 (OpenJDK 21.0.12). TypeScript 5.x on Node 22.

**Primary Dependencies**:
- Backend: Spring Boot 4.1.1, Spring AI 2.0.1 (`spring-ai-starter-model-google-genai`, SDK
  `google-genai`), Spring MVC, and Reactor. No new backend dependencies.
- Frontend: React 19, Vite 6, Vitest 3, React Testing Library. **New**: `react-markdown@^10.1.0`
  and `remark-gfm@^4.0.1` (current majors, checked with `npm view`). No `rehype-raw`.

**Storage**: None. Spring AI `MessageWindowChatMemory` stays in process. Thinking is never stored.

**Testing**: JUnit 5, Mockito (mocked `ChatModel`), `StepVerifier`, `@WebMvcTest`/MockMvc,
opt-in live ITs gated on `GOOGLE_API_KEY`. Vitest + Testing Library + `user-event` on the frontend.

**Target Platform**: JVM server plus a static browser bundle (as in 001).

**Project Type**: Web application (`backend/` + `frontend/`).

**Performance Goals**: First visible output (thinking or answer) in about 2 s for at least 95% of
messages (SC-001). The spike measured 2.0 to 2.8 s, including a cold client, so this is checked on a
warm server in the quickstart. Markdown re-render on each token must not cause visible jank for
answers up to the 2048-token output limit. Earlier messages are memoized.

**Constraints**:
- 30 s first output and 60 s overall deadlines, unchanged.
- Thinking never in `token` events, memory, or logs.
- No raw HTML rendering.
- The bundle must pass `verify:no-secrets`.
- A client built before this feature must still work (it ignores `thinking`).

**Scale/Scope**: Unchanged MVP (single instance, in-process state). About 7 backend files changed
or added and about 7 frontend files, plus tests and docs.

**Open unknowns**: none. Every NEEDS CLARIFICATION was resolved in [research.md](research.md). The
remaining checks during implementation are listed there under "Open items".

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

Constitution version 2.1.0.

| # | Principle / rule | Pre-research | Post-design | How the plan satisfies it |
|---|------------------|--------------|-------------|---------------------------|
| I | Scope Discipline | PASS | PASS | Only spec 003 scope. No persistence of thinking or chats (feature 004), no thinking replay, no user-controlled budget, no Markdown in thinking. The Markdown dependencies serve FR-016 directly. |
| II | Secrets Stay in the Backend | PASS | PASS | No new secret. The key stays in `GenAiClientConfig`. The spike writes only counts and status codes. Thinking and answer text are never logged. The new npm packages are client-side renderers with no key access. `npm run build && npm run verify:no-secrets` is a quickstart step and a task. |
| III | Grounded Support Persona | PASS | PASS | In native mode the system prompt is unchanged, and it already contains nothing unsafe to show. In tags mode an instruction is appended from `prompts/thinking-tags.st`, still backend-only. `GuardrailEvalIT` records thinking next to each reply for human review (FR-006). The workflow gate (an off-topic prompt and a pricing prompt) is run with thinking on. |
| IV | Resilient, Streamed Provider Calls | PASS | PASS | Thinking is streamed only as the `thinking` event and never mixed into `token`, enforced by the classifier and tests. A separate, distinct, collapsible bubble with `aria-expanded`/`aria-controls` and `aria-live="off"`. Not in memory and not resent to the model. Gated by `support.reply.thinking.enabled` (default `true`), and with `false` there are no `thinking` events (server-side drop, because Gemma ignores `includeThoughts=false`). The first-output timeout counts thinking or answer. HTTP timeout, retry cap, and error mapping are unchanged. |
| V | Layered, Configuration-Driven Design | PASS (required work listed) | PASS (required work listed) | Controller: only `toSse` gains a case. Service: `ChatService`, classifiers, and splitter in `chat`. Config: `ChatClientConfig` (advisor removed, classifier bean, tags prompt) and `SupportProperties`. Provider-specific options stay inside the classifier, not in `ChatService`. The model name, `include-thoughts`, `max-output-tokens`, and the switch are properties. Memory is still Spring AI `ChatMemory`, in process. **Required work before code**: update `001-prd.md` Section 8 and `specs/001-tech-support-chat/contracts/sse-events.md` (plus the OpenAPI description line) to describe `thinking`. The exact edits are in [contracts/sse-thinking-event.md](contracts/sse-thinking-event.md#required-edits-to-the-base-documents). |
| VI | Authenticated Access and Account Security | PASS | PASS | No auth surface changes. Feature 002 is planned but not yet implemented in code. This feature keeps the service's memory key handling isolated in `ChatService`, so 002's composite user and conversation key drops in unchanged. When 002 lands, `401`/`404` behaviour covers the same endpoint. One reply with thinking is still one `POST`, so it counts once toward rate limits (FR-028). |
| Tech | Constraints (Java/Spring AI, React+TS, `gemma-4-26b-a4b-it`) | PASS | PASS | Same stack and model. Provider timeouts are still in properties. |
| Workflow | Persona change verified with off-topic and pricing prompts | PASS | PASS | Quickstart step 10, with thinking on. Required again only if tags mode is enabled, because that changes the prompt. |
| Workflow | `CLAUDE.md` matches reality | OPEN (required work) | OPEN (required work) | A task updates the architecture notes (thinking event, separate bubble, memory written by the service, the two `support.reply.thinking.*` properties) and adds the `ThinkingSmokeIT` command. |
| Workflow | PR states how it was verified | PASS | PASS | Quickstart steps 2 to 12. |

**Gate result**: all principles PASS. The contract and documentation updates are **required
work** that must come first in tasks (Constitution V, FR-030). They are not violations.

### Behaviour changes beyond the spec (justified)

| Change | Why | Simpler alternative rejected because |
|--------|-----|-------------------------------------|
| A blank answer (with or without thinking) now ends `interrupted` with Retry, and stores nothing in memory | The spec clarification requires it for thinking-only replies. Applying it with the switch off too avoids an empty "complete" bubble and an empty assistant message in memory (research R-10). | Special-casing "only when thinking was present" adds a branch for no user benefit. |
| `ConversationRegistry.commitTurn` guard | Memory is now written at stream end, so New chat racing the commit could resurrect a cleared turn (research R-6). | No guard violates FR-026 in a narrow but real window. |
| Fallback route (`mode=tags`) built although the native route works | The user's direction requires both routes behind one interface. The model is a preview, and native thoughts could change without notice. | Building it later would need a code change during an incident. Now it is a property change. |

## Project Structure

### Documentation (this feature)

```text
specs/003-thinking-answer-bubbles/
├── plan.md                    # This file
├── research.md                # Phase 0 (spike R-1 results, decisions R-2 to R-14)
├── data-model.md              # Phase 1
├── quickstart.md              # Phase 1 (manual and automated validation)
├── contracts/
│   └── sse-thinking-event.md  # Phase 1: delta to 001 sse-events.md, plus required base edits
├── checklists/requirements.md # From /speckit-specify
└── tasks.md                   # Phase 2 (/speckit-tasks; not created here)
```

Also edited by this feature (contract first): `specs/001-tech-support-chat/contracts/sse-events.md`,
`specs/001-tech-support-chat/contracts/chat-api.openapi.yaml` (one description line), `001-prd.md`
Section 8, and `CLAUDE.md`.

### Source Code (repository root)

```text
backend/
├── src/main/java/ai/caramel/support/
│   ├── chat/
│   │   ├── ChatEvent.java                 ~ add record Thinking(String text)
│   │   ├── ChatService.java               ~ chatResponse() + classifier; manual memory commit; no restoreMemory
│   │   ├── ReplyPartClassifier.java       + interface: classify(Flux<ChatResponse>), requestOptions(boolean)
│   │   ├── NativeThoughtClassifier.java   + routes each Generation by "isThought" metadata
│   │   ├── TaggedThinkingClassifier.java  + fallback: drops isThought parts, splits <thinking> tags
│   │   ├── ThinkingTagSplitter.java       + streaming state machine (tags split across chunks)
│   │   └── ConversationRegistry.java      ~ add commitTurn(id, Runnable) guarded against remove()
│   ├── config/
│   │   ├── ChatClientConfig.java          ~ drop MessageChatMemoryAdvisor; ReplyPartClassifier bean by mode;
│   │   │                                    append thinking-tags.st to the system prompt only when mode=tags
│   │   └── SupportProperties.java         ~ Reply.Thinking(enabled=true, mode=NATIVE) + ThinkingMode enum
│   └── web/
│       └── ChatController.java            ~ toSse: Thinking -> "thinking" with JSON-string data
├── src/main/resources/
│   ├── application.properties             ~ include-thoughts=true, max-output-tokens=2048, support.reply.thinking.*
│   └── prompts/thinking-tags.st           + fallback instruction (used only when mode=tags)
└── src/test/java/ai/caramel/support/
    ├── TestSettings.java                  ~ build Reply with Thinking
    ├── chat/ChatServiceThinkingTest.java  + new
    ├── chat/ThinkingTagSplitterTest.java  + new
    ├── chat/ChatServiceStreamTest.java    ~ no advisor; GoogleGenAiChatOptions defaults on the mock
    ├── chat/ChatServiceFailureTest.java   ~ same; restore assertions become "unchanged" assertions
    ├── chat/MemoryWindowTest.java         ~ memory written by the service
    ├── chat/ConversationIsolationTest.java~ memory written by the service
    ├── web/ChatControllerStreamTest.java  ~ thinking frames case
    ├── live/ThinkingSmokeIT.java          + spike R-1 (written and run during planning)
    └── live/GuardrailEvalIT.java          ~ record thinking next to each reply in the report

frontend/
├── package.json                           ~ + react-markdown ^10.1.0, remark-gfm ^4.0.1
├── src/
│   ├── types/chat.ts                      ~ thinking event; ChatMessage thinking fields
│   ├── api/sseParser.ts                   ~ decode "thinking" like "token"
│   ├── hooks/useChat.ts                   ~ thinking transitions (research R-13)
│   ├── components/ThinkingBubble.tsx      + toggle, label, scroll region, aria-live="off"
│   ├── components/MarkdownContent.tsx     + react-markdown + remark-gfm; safe a/img; Copy on pre; table wrapper
│   ├── components/MessageBubble.tsx       ~ ThinkingBubble above the answer; MarkdownContent for assistant; memo
│   └── styles.css                         ~ thinking bubble, markdown, code block, table overflow
└── tests/
    ├── api/sseParser.test.ts              ~ thinking cases
    ├── hooks/useChat.thinking.test.tsx    + new
    ├── components/ThinkingBubble.test.tsx + new
    ├── components/MarkdownContent.test.tsx+ new
    └── components/MessageBubble.test.tsx  + new (composition and pending-indicator rule)
```

**Structure Decision**: Keep the 001 web-application layout and its three backend layers. All new
backend types live in `chat` (service layer), except the bean wiring and properties in `config`. The
frontend adds two leaf components and keeps state in `useChat`.

## Design Notes

### `ChatService.stream` shape (native or tags, same code)

```text
tryBeginTurn(id) or throw ConversationBusyException                  (unchanged, synchronous)
Flux.defer:
  history  = chatMemory.get(id)
  answer   = new StringBuilder()
  spec     = chatClient.prompt().messages(history).user(message)
  opts     = classifier.requestOptions(thinking.enabled)    -> if non-null, spec.options(opts)
  events   = classifier.classify(spec.stream().chatResponse())
               .filter(e -> thinking.enabled || !(e instanceof Thinking))
               .doOnNext(e -> if Token, answer.append(text))
               .timeout(first-output 30 s).takeUntilOther(deadline 60 s -> TIMEOUT)
  return events
     .concatWith(fromRunnable: if answer not blank ->
                   conversations.commitTurn(id, () -> chatMemory.add(id, [UserMessage, AssistantMessage(answer)])))
     .concatWith(Done)
     .onErrorResume(e -> Failed(errorMapper.map(e)))                  (no memory restore)
.doOnSubscribe(attachTurn) .doOnTerminate(endTurn) .doOnCancel(endTurn)  (unchanged semantics)
```

`clear(id)` is unchanged in order: `conversations.remove(id)` (cancels the turn and blocks a pending
commit), then `chatMemory.clear(id)`.

### Frontend composition

```text
<article class="bubble bubble--assistant">
  <header>Caramel AI support</header>
  {thinking.trim() && <ThinkingBubble text status startedAt endedAt />}   aria-live="off" subtree
  {!hideAnswerBody && <div class="bubble__text"><MarkdownContent source={content}/>{cursor}</div>}
  {interrupted note / ErrorBanner / Retry, unchanged}
</article>
```

## Test Plan

| Test class | Layer | What it proves | Spec refs |
|------------|-------|----------------|-----------|
| `ChatServiceThinkingTest` (new) | backend unit, mocked `ChatModel` | (1) A thought and an answer `Generation` in the **same** `ChatResponse`, and (2) in **separate** responses, give `Thinking` then `Token` in order, then `Done`. (3) Thinking after the answer stays `Thinking`. (4) Memory after `Done` is exactly `[UserMessage(q), AssistantMessage(answer only)]`. (5) A failure after thinking leaves memory unchanged. (6) Cancel leaves memory unchanged. (7) `enabled=false` emits no `Thinking` and the captured `Prompt` has `getIncludeThoughts()==false`, using `GoogleGenAiChatOptions` defaults on the mock. (8) A first `Thinking` satisfies the first-output timeout, but a dropped thought (disabled) does not (virtual time). (9) Thinking-only gives `Done` with no memory write. (10) `clearDuringCommitLeavesMemoryEmpty`. (11) History is sent: the captured prompt has `[system, prior user, prior assistant, user]`. (12) `mode=tags` through `TaggedThinkingClassifier` gives the same event and memory guarantees. | FR-001, 002, 004, 005, 027, 029; SC-002, SC-005 |
| `ThinkingTagSplitterTest` (new) | backend unit | Every split position of `"pre<thinking>reason</thinking>answer"` across 2 chunks, and a sample of 3-chunk splits. No tags gives all `Token`. An unclosed `<thinking>` gives all `Thinking` after it. Near-miss `"<thin" + "g>"` stays answer text. `flush()` releases held text. Only answer text accumulates. | FR-002 (fallback) |
| `ChatServiceStreamTest` (update) | backend unit | Existing order, no-buffering, and error mapping without the advisor. Mock defaults are `GoogleGenAiChatOptions`. | 001 regression, SC-003 |
| `ChatServiceFailureTest` (update) | backend unit | Failed and timed-out turns leave memory as it was before the turn (now by never writing). Turn released before the terminal signal. | FR-029 |
| `MemoryWindowTest` (update) | Spring context, mocked model | The first turn survives 12 turns, and the oldest turns are evicted beyond 40, with service-written memory. | 001 R-10 |
| `ConversationIsolationTest` (update) | Spring context, mocked model | Two conversation ids never share memory with service-written memory. | 001 FR-005 |
| `ChatControllerStreamTest` (update) | `@WebMvcTest` | A new case: the service emits `Thinking("a\nb")`, `Token`, `Done`, and the body contains `event:thinking` with `data:"a\nb"` (a JSON string) before `event:token`. A first `Thinking` then a provider `Failed` gives an in-stream `error`, not 503. | FR-001, FR-003 |
| `ThinkingSmokeIT` (new, live, opt-in) | live | Spike R-1 probes: thought and answer counts, finish reasons, status codes. | Assumption 1, R-1 |
| `GuardrailEvalIT` (update, live, opt-in) | live | Records thinking next to each reply for review. Pass checks stay on the answer. | FR-006, SC-008 |
| `sseParser.test.ts` (update) | frontend unit | `thinking` is decoded as a JSON string with newlines. Malformed `thinking` is ignored. Unknown events are still ignored. Mixed `thinking`/`token` order is kept. | FR-001, FR-003 |
| `useChat.thinking.test.tsx` (new) | frontend hook | Thinking appends. The first token sets `done` and `thinkingEndedAt`. Late thinking appends without status change. An error or missing terminal while thinking gives `stopped`. An error after the answer keeps `done`. `done` with a blank answer gives `interrupted` and thinking `done`. Retry clears content, thinking, and timestamps. Thinking never enters `content`. | FR-010, 011, 023–026; SC-002, SC-007 |
| `ThinkingBubble.test.tsx` (new) | frontend component | Expanded while streaming. Auto-collapses when status becomes `done`. Click, Enter, and Space toggle with `aria-expanded` in sync. `aria-controls` matches the region id. A manual toggle blocks auto-collapse. Labels "Thinking…", "Thought for 1 second", "Thought for 3 seconds", "Stopped". Root `aria-live="off"`. The text is plain (`<b>x</b>` and `**x**` appear literally). | FR-009, 010, 012, 013; SC-006 |
| `MarkdownContent.test.tsx` (new) | frontend component | Renders headings, lists, tables, inline code, and fenced code. Copy writes the exact code (no fence, no language, no trailing newline) and shows "Copied". A rejected clipboard shows "Copy failed". Allowed links have `target="_blank"` and `rel="noopener noreferrer"`. `javascript:`, `data:`, and relative links render as text. Images render no `img`. `<img src=x onerror=alert(1)>` and `<script>alert(1)</script>` appear as text, with zero `img` and `script` elements. An unclosed fence renders without throwing. | FR-016–022; SC-004, SC-009, SC-010 |
| `MessageBubble.test.tsx` (new) | frontend component | The thinking bubble renders above the answer only when thinking is non-blank. The empty pending answer body is hidden while only thinking streams. User messages stay plain text (no Markdown). The error and Retry stay on the answer bubble. | FR-007, 015, 016, 023 |
| Existing `useChat.*.test.tsx`, `ErrorBanner.test.tsx` | frontend | Unchanged. They must still pass (SC-003). | SC-003 |

## Implementation Order (input for /speckit-tasks)

1. **Contract first**: edit `sse-events.md`, the OpenAPI description line, `001-prd.md` Section 8, and
   `CLAUDE.md` (Constitution V, FR-030).
2. Backend: `ChatEvent.Thinking`, `SupportProperties.Reply.Thinking`, `ReplyPartClassifier` and its
   native implementation, the `ChatService` rewrite, `ConversationRegistry.commitTurn`, the
   `ChatClientConfig` changes, properties, and `ChatController.toSse`. Write the tests first
   (`ChatServiceThinkingTest`, controller case), then update the existing tests.
3. Backend fallback: `ThinkingTagSplitter`, `TaggedThinkingClassifier`, `prompts/thinking-tags.st`,
   and their tests.
4. Frontend: types, parser, `useChat`, `ThinkingBubble`, `MarkdownContent`, `MessageBubble`, and
   styles, each with its tests.
5. Live checks: `ThinkingSmokeIT`, the `GuardrailEvalIT` update, then quickstart steps 3 to 12, and
   `npm run build && npm run verify:no-secrets`.

## Complexity Tracking

No constitution violations. The three justified behaviour changes above are the only additions beyond
the spec.
