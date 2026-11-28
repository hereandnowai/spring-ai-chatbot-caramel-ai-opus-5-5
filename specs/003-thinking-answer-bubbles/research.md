# Research: Thinking and Answer Bubbles

**Feature**: [spec.md](spec.md) | **Plan**: [plan.md](plan.md) | **Date**: 2026-11-28

Each entry gives the decision, the rationale, the alternatives, and an evidence label:

- **Verified**: checked against the Spring AI 2.0.1 jars in `~/.m2` (with
  `.claude/skills/spring-ai/scripts/verify-spring-ai.sh` or `javap`), or by a live call.
- **Unverified**: still needs a check during implementation. Each one names the task or test that settles it.

## R-1. Spike: does `gemma-4-26b-a4b-it` return native thought parts? (gates the design)

- **Decision**: **Native thoughts** (decision rule outcome (a)). Use `support.reply.thinking.mode=native`.
  The tag-based fallback (R-8) is still built behind the same interface, because the spike
  showed native thoughts working but the model is a preview and the provider is flaky (see below).
- **How it was measured**: `backend/src/test/java/ai/caramel/support/live/ThinkingSmokeIT.java`
  (skipped without `GOOGLE_API_KEY`). It streams one real support question through a plain
  `ChatClient` with the production system prompt, calls `.stream().chatResponse()`, and counts parts by the
  `isThought` metadata. It writes only counts, finish reasons, and error class or status code to
  `backend/target/eval-report/thinking-spike.txt`, never model text (Constitution II).
- **Results** (2026-11-28, four runs; "503" is `ServerException http=503 UNAVAILABLE`; run 1
  recorded only the exception class):

  | Probe | Run 1 | Run 2 | Run 3 | Run 4 |
  |-------|-------|-------|-------|-------|
  | `includeThoughts=true`, `maxOutputTokens=1024` | 39 thought / 6 answer parts, 3,859 / 416 chars, finish `MAX_TOKENS`, first part 2.8 s | 5xx | 503 | 38 / 7 parts, 3,676 / 590 chars, `MAX_TOKENS`, 2.3 s |
  | `includeThoughts=true`, `maxOutputTokens=2048` | 31 / 39 parts, 3,039 / 3,494 chars, `STOP`, 2.2 s | 25 / 37 parts, 2,343 / 3,489 chars, `STOP`, 2.2 s | 503 | 38 / 38 parts, 3,711 / 3,568 chars, `STOP`, 2.1 s |
  | `includeThoughts=true`, `thinkingBudget=512` | 4xx (`ClientException`) | 4xx | 400 | 400 |
  | `includeThoughts=false`, `maxOutputTokens=2048` | 5xx | **21 thought** / 44 answer parts, `STOP`, 2.1 s | 503 | **30 thought** / 38 answer parts, `STOP`, 2.0 s |
  | `includeThoughts=false` (repeat) | not run | 5xx | 503 | 503 |
  | `includeThoughts` unset | not run | 5xx | 503 | **36 thought** / 37 answer parts, `STOP`, 2.1 s |

- **Findings**:
  1. Thought parts arrive with `isThought=true`, so the native route works through the Google GenAI starter.
  2. Every streamed `ChatResponse` held exactly one `Generation` (`multiGen=0`). The design still
     iterates `getResults()`, because the 2.0.1 code maps each `Part` to its own `Generation` and
     a multi-part chunk is allowed (R-2).
  3. **Gemma returns thought parts whatever `includeThoughts` says.** With `includeThoughts=false`, 21
     and 30 parts came back marked `isThought=true`. With the flag unset, 36 did. So the server MUST
     drop thought parts itself when thinking is disabled (R-4). Sending `includeThoughts(false)` is
     kept, as directed, because it is harmless and correct for models that honour it. It is not what
     enforces the switch. This also means the current 001 code streams Gemma's thoughts to
     customers as answer text today, and stores them in memory. That code has no `include-thoughts`
     property, and with one generation per chunk `.stream().content()` forwards every part. This
     feature fixes that as a side effect, and the fix holds even with `enabled=false`.
  4. `thinkingBudget` is rejected with HTTP 400. Do not set `thinking-budget`. `thinking-level` is not
     set either (user direction: Spring AI validates it per model and rejects unsupported models).
  5. The 503s hit thoughts-on and thoughts-off probes alike, and the same probe succeeded in another
     run, so they are provider overload, not a rejection of the configuration. Other sessions on this
     machine share the provider quota. The 001 `PROVIDER_UNAVAILABLE` mapping already covers 503.
  6. Time to first part (a thought) was 2.0 to 2.8 s, including the client's cold start. This sits
     at the edge of the ~2 s target (SC-001). The quickstart measures it on a warm server.
- **Alternatives considered**: Tag fallback as the only route (rejected: native thoughts work and
  need no prompt change). The OpenAI-compatible endpoint (rejected: the native starter works, and
  001 R-1 keeps it only as a fallback).
- **Evidence**: **Verified** by live calls (runs 2 and 4 cover every probe).
- **2026-11-28 (implementation, T007)**: re-run of `ThinkingSmokeIT`. `includeThoughts=true`,
  `maxOutputTokens=1024`: 18 thought / 27 answer parts, finish `MAX_TOKENS`, first part 2.7 s.
  `includeThoughts=true`, `maxOutputTokens=2048`: 503. `thinkingBudget=512`: 400.
  `includeThoughts=false`, `maxOutputTokens=2048`: 21 thought / 42 answer parts, `STOP`, 2.3 s.
  `includeThoughts=false` (repeat): 35 thought / 40 answer parts, `STOP`, 2.2 s.
  `includeThoughts` unset: 503. Every successful probe returned thought parts > 0 and answer parts > 0.
  Outcome (a) confirmed: `support.reply.thinking.mode=native` and `include-thoughts=true` kept.
  The tag-splitter tasks T017–T021 (and T025) are skipped.
- **2026-11-28 (polish, T067, quickstart step 3)**: `ThinkingSmokeIT` run three times (runs 1 and 2
  hit provider 503s on the key probe). Run 3: `includeThoughts=true`, `maxOutputTokens=2048`: 20 thought /
  43 answer parts, finish `STOP`, first part 2.0 s, which meets the quickstart expectation.
  `includeThoughts=true`, `maxOutputTokens=1024`: 503 in all three runs. `thinkingBudget=512`: 400 in all
  three runs (still rejected). `includeThoughts=false` and unset: thought parts > 0 in every successful
  probe (18 to 42 thought parts, `STOP`, first part 2.0 to 2.3 s), so the server-side drop (R-4) is still
  required. No fallback needed: mode stays `native`.

## R-2. Streaming API: `.stream().chatResponse()` and routing by `isThought`

- **Decision**: `ChatService` switches from `.stream().content()` to `.stream().chatResponse()`.
  Each `ChatResponse` is expanded with `getResults()` (null-safe). Each `Generation` is routed by
  `Boolean.TRUE.equals(generation.getOutput().getMetadata().get("isThought"))`. Thoughts become
  `ChatEvent.Thinking(text)` and other parts become `ChatEvent.Token(text)`. Parts with empty or
  null text are skipped. The routing lives behind `ReplyPartClassifier` (R-8).
- **Rationale**: `.content()` and Spring AI's `MessageAggregator` read only `getResult()`, the first
  generation. With thoughts on, thought text would leak into the answer, and answer parts in later
  generations would be dropped.
- **Evidence**: **Verified** in bytecode. `GoogleGenAiChatModel.lambda$responseCandidateToGeneration$17`
  builds one `AssistantMessage` per `Part`, with `properties` containing `isThought` set to
  `Part.thought().orElse(false)`.

## R-3. Memory written by the service, not by `MessageChatMemoryAdvisor`

- **Decision**: Remove `MessageChatMemoryAdvisor` from `ChatClientConfig`. In `ChatService.stream`,
  inside `Flux.defer`:
  1. `history = chatMemory.get(conversationId)`.
  2. `chatClient.prompt().messages(history).user(message)...stream().chatResponse()`.
  3. Accumulate answer text (`Token` events only) in a per-subscription `StringBuilder`.
  4. Only after normal completion, and only if the answer is not blank, call
     `chatMemory.add(conversationId, List.of(new UserMessage(message), AssistantMessage.builder().content(answer).build()))`
     through the registry guard (R-6). Then emit `Done`.
  5. On error or cancel, write nothing. `restoreMemory` and the snapshot are deleted.
- **Rationale**: The advisor's streaming path aggregates with `getResult()`, so it would save
  thought text into memory (FR-004 violation) or lose answer parts. Writing after completion
  makes failed and cancelled turns leave memory unchanged by construction (FR-029), so the
  001 R-11 snapshot-and-restore is no longer needed.
- **Prompt order**: `DefaultChatClientUtils` builds `[system (defaultSystem), ...messages(history), user]`.
  History holds only user and assistant messages, because the system prompt is never written to
  memory. The 40-message window (001 R-10) still applies, because `MessageWindowChatMemory.add`
  evicts as before. Turns are added as pairs, so eviction keeps whole turns.
- **Evidence**: **Verified** signatures: `ChatClientRequestSpec.messages(List<Message>)`,
  `UserMessage(String)`, `AssistantMessage.builder().content(String).build()`,
  `ChatMemory.add(String, List<Message>)`, `get(String)`, `clear(String)`.
- **Alternatives**: Keep the advisor and post-process memory (rejected: the advisor has already
  written the wrong content, and the fix would be fragile). A custom advisor (rejected: more code
  than three lines in the service, for no reuse).

## R-4. Thinking switch (`support.reply.thinking.enabled`)

- **Decision**: `SupportProperties.Reply.Thinking(boolean enabled = true, ThinkingMode mode = NATIVE)`.
  When `enabled=false`:
  1. The request carries `.options(GoogleGenAiChatOptions.builder().includeThoughts(false))`. The
     builder is supplied by the classifier (`ReplyPartClassifier.requestOptions(false)`), so the
     provider-specific class stays out of `ChatService`.
  2. `ChatService` drops every `Thinking` event before the timeout operators, so no `thinking` SSE
     event can be sent (FR-005, SC-005). This step is required, not defensive: R-1 finding 3 shows
     Gemma returns thought parts even with `includeThoughts=false`.
- **How per-request options combine**: `DefaultChatClientUtils` starts from
  `chatModel.getOptions().mutate()` and calls `combineWith(requestBuilder)`.
  `GoogleGenAiChatOptions.AbstractBuilder.combineWith` copies only non-null fields, including
  `includeThoughts`. So the per-request `includeThoughts(false)` keeps the configured model,
  temperature, and `maxOutputTokens`. **Verified** in bytecode.
- **Test consequence**: In unit tests the mocked `ChatModel.getOptions()` must return
  `GoogleGenAiChatOptions.builder().build()`, not the generic `ChatOptions.builder().build()`.
  Otherwise the generic builder's `combineWith` drops the Google fields, and the test cannot
  assert `getIncludeThoughts() == false` on the captured `Prompt`.
- **Note**: `GoogleGenAiChatModel.buildRequestPrompt` uses a prompt's options as they are and falls
  back to model defaults only when they are null. This matters only for direct `ChatModel.stream(Prompt)`
  calls (tests and spikes). `ChatClient` always supplies merged options.

## R-5. Configuration values

- **Decision** (`application.properties`):
  ```properties
  spring.ai.google.genai.chat.include-thoughts=true
  spring.ai.google.genai.chat.max-output-tokens=2048
  support.reply.thinking.enabled=true
  support.reply.thinking.mode=native
  ```
  `thinking-budget` and `thinking-level` are not set (R-1 finding 4).
- **Output tokens**: R-1 showed `1024` truncating the answer (`MAX_TOKENS` after about 400 answer
  characters, with roughly 3,700 to 3,900 characters of thinking, in two runs). `2048` finished with
  `STOP` and complete answers of about 3,500 characters in all successful runs. Choose **2048**. If later evals
  show `MAX_TOKENS` on long troubleshooting answers, raise it to 3072 and record the change here.
  The 60 s overall deadline still bounds the reply.
- **Property keys**: **Verified** with `verify-spring-ai.sh props spring.ai.google.genai.chat`
  (`include-thoughts`, `thinking-budget`, `thinking-level`, `max-output-tokens` exist).
- **Tags mode**: if `mode=tags`, the operator also sets `include-thoughts=false`, and the
  `TaggedThinkingClassifier` asks for `includeThoughts(false)` on every request anyway.

## R-6. Memory commit versus New chat (race)

- **Decision**: Add `ConversationRegistry.commitTurn(conversationId, Runnable write)`. It runs
  `write` only while the conversation's entry is still registered with a turn in flight, and it
  runs under the entry's lock. `remove` (called by `ChatService.clear` before `chatMemory.clear`)
  takes the same lock.
- **Rationale**: Memory is now written at the end of the stream. If New chat arrives just as the
  stream completes, the write could otherwise land after `chatMemory.clear`, and the cleared
  conversation would keep its last turn. There are two orders. If the commit runs first, `clear`
  then wipes it. If `remove` runs first, the commit sees no entry and skips. Either way, the
  memory ends up empty.
- **Alternatives**: No guard (rejected: a real, if narrow, FR-026 violation). A global lock
  (rejected: it serialises every conversation).
- **Evidence**: **Unverified**. It is pinned by `ChatServiceThinkingTest.clearDuringCommitLeavesMemoryEmpty`.

## R-7. Timeouts with thinking

- **Decision**: Keep the 001 operators unchanged and apply them to the classified event stream,
  after empty parts and disabled thinking are filtered out:
  `.timeout(Mono.delay(firstTokenTimeout), ignored -> Mono.never())` and
  `.takeUntilOther(Mono.delay(deadline).then(Mono.error(TIMEOUT)))`.
- **Rationale**: The first element of that stream is the first *visible* output, whether it is
  thinking or answer (FR-027, Constitution IV). Filtering first means that an empty part, or a
  dropped thought when thinking is disabled, cannot satisfy the first-output timeout.
- **Evidence**: Operator semantics unchanged from 001 R-5 (**Verified** there by `StepVerifier` with
  virtual time). New cases: the first `Thinking` cancels the first-token timer, and dropped
  thoughts do not.

## R-8. One interface for both routes: `ReplyPartClassifier`

- **Decision**:
  ```text
  interface ReplyPartClassifier {
      Flux<ChatEvent> classify(Flux<ChatResponse> responses);   // emits Thinking / Token only
      ChatOptions.Builder<?> requestOptions(boolean thinkingEnabled); // null = no per-request options
  }
  NativeThoughtClassifier   : routes each Generation by isThought.
                              requestOptions(false) = includeThoughts(false), requestOptions(true) = null.
  TaggedThinkingClassifier  : drops isThought parts, then feeds the remaining text through a per-subscription
                              ThinkingTagSplitter and flushes it at the end.
                              requestOptions(any) = includeThoughts(false).
  ```
  The bean is chosen in `ChatClientConfig` with a `switch` on `support.reply.thinking.mode`. In
  `tags` mode, `ChatClientConfig` also appends `prompts/thinking-tags.st` to the system prompt.
  In `native` mode the system prompt is unchanged.
- **`ThinkingTagSplitter`**: a small state machine (`inThinking`, `pending`). On each chunk it
  finds the next `<thinking>` or `</thinking>` and emits text before it to the current channel.
  It holds back any suffix that could be the start of a tag (for example `"<thi"`), and releases held text
  on `flush()`. An unclosed `<thinking>` leaves everything after it as thinking, which gives an
  empty answer (R-10).
- **Rationale**: One seam lets the operator switch routes with a property and no code change,
  which is the fallback the spike's decision rule demands. The service code is the same for both.
- **Alternatives**: `@ConditionalOnProperty` beans (rejected: a `switch` in one `@Bean` is clearer
  and fails on an unknown value at bind time through the enum). Splitting in the frontend (rejected:
  FR-002 requires that `token` events never carry thinking, and old clients must stay correct).

## R-9. SSE encoding of `thinking`

- **Decision**: `ChatController.toSse` maps `ChatEvent.Thinking` to `event: thinking` with
  `data: <JSON string>`, encoded exactly like `token` (`objectMapper.writeValueAsString(text)`).
  The `switchOnFirst` pre-stream rule is unchanged. Only a first `Failed` event with a provider
  code becomes HTTP 503. A first `Thinking` event means the stream has started, so a later failure
  is an in-stream `error` event.
- **Compatibility**: The 001 client rule "ignore unknown event names" means old clients drop
  `thinking` and still render the full answer (FR-003, SC-011). Contract delta:
  [contracts/sse-thinking-event.md](contracts/sse-thinking-event.md).

## R-10. Thinking but no answer

- **Decision**: Server: if the stream completes normally with a blank answer, nothing is written to
  memory, and the stream still ends with `done`. Client: a `done` with blank `content` marks the
  reply `interrupted`, with no error object. The UI shows the 001 note "This reply was interrupted." with
  Retry. The thinking bubble takes `thinkingStatus = 'done'` and its duration ends at the `done`
  time ("Thought for N seconds"), as the spec clarification requires.
- **Rationale**: The spec asks for the finished label, not "Stopped". An `error` event would make the
  client show "Stopped", so it is not used. Not saving an empty assistant message keeps the next
  turn's context clean.
- **Behaviour change, deliberate**: with thinking off, an empty model reply used to show an empty
  "complete" bubble and store an empty assistant message. It now shows the interrupted note with
  Retry and stores nothing. This is a defect fix and is listed in the plan.

## R-11. Frontend Markdown: `react-markdown` + `remark-gfm`

- **Decision**: Add `react-markdown@^10.1.0` and `remark-gfm@^4.0.1` (current majors per `npm view`
  on 2026-11-28; the `react >=18` peer dependency fits React 19). Do not add `rehype-raw`.
  `MarkdownContent` passes `remarkPlugins={[remarkGfm]}` and these component overrides:
  - `a`: render `<a href target="_blank" rel="noopener noreferrer">` only when the href parses as
    an absolute URL with protocol `http:`, `https:`, or `mailto:`. Otherwise render the link text in
    a `<span>`. This is stricter than react-markdown's default `urlTransform`, which also allows
    `irc`, `ircs`, `xmpp`, and relative URLs (FR-018).
  - `img`: never render `<img>`. Render the alt text, or a safe link to the address with the alt text
    (or the address) as its label when the address is allowed (FR-020).
  - `pre`: wrap the block in a container with a "Copy" button. The copied text is the code element's
    text content minus the single trailing newline the parser adds. The language name and fences are
    not in it. `navigator.clipboard.writeText` is used. "Copied" shows for about 2 s on success and
    "Copy failed" on rejection or when the clipboard API is missing (FR-017).
  - `table`: wrapped in a `div` with `overflow-x: auto` (FR-022). `pre` also gets `overflow-x: auto`.
- **XSS**: Without `rehype-raw`, react-markdown escapes raw HTML in Markdown and does not render it, so
  `<img src=x onerror=alert(1)>` and `<script>` appear as text (FR-019). No
  `dangerouslySetInnerHTML` anywhere. `MarkdownContent.test.tsx` asserts no `img` or `script`
  element and that the literal text is visible (SC-004).
- **Streaming**: Re-render Markdown on every update (user direction: no extra parsing library). An
  unclosed fence renders as a code block to the end of the text, so the layout stays intact (FR-021).
  `MessageBubble` is wrapped in `React.memo`, and messages are patched immutably, so earlier
  messages are not parsed again on every token.
- **Thinking text**: rendered as a plain text node in an element with `white-space: pre-wrap`
  (FR-009). It is never passed to `MarkdownContent`.
- **Evidence**: Package versions **Verified** with `npm view`. The escaping behaviour is documented by
  react-markdown ("escapes HTML ... or ignores it, with skipHtml"). **Unverified** locally until
  `MarkdownContent.test.tsx` runs.

## R-12. Thinking bubble accessibility and behaviour

- **Decision**:
  - Root `<section className="thinking">` with `aria-live="off"`, above the answer inside the same
    assistant `<article>`. The whole bubble, including its status label, sits in an `aria-live="off"`
    subtree. So neither streaming thinking nor "Thought for N seconds" interrupts the parent log's
    polite announcements of the answer (FR-013).
  - The toggle is a native `<button type="button" aria-expanded aria-controls={regionId}>`, so Enter,
    Space, click, and touch work with no extra handlers (FR-012). It uses the visible focus ring already in
    `styles.css`. The label is "Thinking…" while streaming, "Thought for N seconds" (or "1 second") when
    done, and "Stopped" when stopped.
  - The region is `<div id={regionId} hidden={!expanded}>` with `max-height: 15lh` (fallback
    `22.5em`), `overflow: auto`, and `white-space: pre-wrap`.
  - Expanded state is component state, not part of `ChatMessage`. Its initial value is
    `thinkingStatus === 'streaming'`. A `userToggled` ref records any manual toggle during the
    reply. When `thinkingStatus` leaves `streaming`, the bubble auto-collapses only if
    `userToggled` is false (spec edge case "The customer changes the toggle while thinking streams").
    Late thinking after the answer starts never re-expands it (FR-011).
  - Auto-scroll: while streaming and expanded, keep `scrollTop` at the bottom unless the
    customer has scrolled up (the distance from the bottom is more than 8 px before the update) (FR-014).
  - `MessageBubble` renders `ThinkingBubble` only when `message.thinking?.trim()` is non-empty
    (FR-015, US2-3). It hides the empty pending answer body while thinking streams and no answer has
    arrived, and brings it back on the first token, an error, or `done` (spec clarification 1).
- **Risk**: Screen-reader support for an `aria-live="off"` subtree nested inside a polite log is
  reported as inconsistent in some screen-reader and browser pairs. Automated tests check
  the attribute (SC-006). The quickstart includes a manual VoiceOver check. If it fails, the fix
  is to move `aria-live="polite"` from `MessageList` to each answer body, leaving thinking outside any
  live region. That is a contained follow-up, not a redesign.
- **Duration**: `N = max(1, round((thinkingEndedAt - thinkingStartedAt) / 1000))`.
  `thinkingStartedAt` is set at the first `thinking` event. `thinkingEndedAt` is set at the first
  `token`, or at `done` if no token came (R-10).

## R-13. Client state transitions for thinking

- **Decision** (`useChat`):
  - `thinking` event: `thinking = (thinking ?? '') + text`. On the first one, set
    `thinkingStatus = 'streaming'` and `thinkingStartedAt = Date.now()`, and set phase to `streaming`.
    If `thinkingStatus` is already `done`, only append text (FR-011).
  - First `token` event: if `thinkingStatus === 'streaming'`, set it to `done` with
    `thinkingEndedAt = Date.now()`. Then append `content` as today.
  - `done`: if thinking is still streaming, set it to `done` (R-10). If `content.trim() === ''`, set
    status to `interrupted`.
  - `error`, a missing terminal event, or abort: if `thinkingStatus === 'streaming'`, set it to `stopped`.
    The answer status follows the 001 rules (`failed` when there is no content, `interrupted` otherwise).
  - `retry`: reset `content`, `thinking`, `thinkingStatus`, `thinkingStartedAt`, and `thinkingEndedAt`
    to empty or undefined before `runReply` (FR-025).
  - `reset` (New chat): unchanged. Aborting and clearing the transcript removes all thinking (FR-026).

## R-14. Guardrails apply to thinking (FR-006, Constitution III)

- **Decision**: The system prompt is unchanged in native mode. It already contains nothing unsafe to
  show a customer: no secrets, no internal notes. `GuardrailEvalIT` collects `Thinking` events
  alongside `Token` events and writes the thinking text into the eval report next to each reply, so
  the human review covers invented pricing or account data in thinking too. Its pass checks stay on the
  answer text. The constitution workflow gate (one off-topic prompt and one pricing prompt) is run
  with thinking on.
- **Logging**: Thinking text is never logged. `ChatService` and `ChatController` add no logging.
  The existing `MessageAggregator` logger stays OFF.

## Open items carried into tasks

1. Contract-first (Constitution V, FR-030): update `001-prd.md` Section 8 and
   `specs/001-tech-support-chat/contracts/sse-events.md` before any code change. Then update `CLAUDE.md`.
2. Pin R-6 (commit versus clear) with a unit test.
3. Manual screen-reader check of the nested `aria-live="off"` (R-12).
4. Measure time to first visible output on a warm server (SC-001, R-1 finding 6).
5. If feature 002 lands first, the memory key becomes its composite user and conversation key.
   This feature changes only *when* and *what* is written, not the key.
6. **Quickstart 4 (T068, 2026-11-28)**: backend only, one `curl` with the quickstart question. Attempts 1, 3
   and 4 got HTTP 503 `PROVIDER_UNAVAILABLE` (provider overload, mapped correctly). The saved run
   (`backend/target/quickstart-step4.txt`) has 34 `thinking` frames, 11 `token` frames, exactly 1 `done`,
   0 `error`, and no frame after `done`. The joined token text reads as an answer with no reasoning in it.
   Two other successful attempts had 21/25/1 and 33/12/1 (thinking/token/done).
   **Wire-format note**: Spring's SSE encoder writes `event:thinking` (no space after the colon), as 001
   already did for `token`/`done`/`error` (`ChatControllerStreamTest` asserts `event:token`). The SSE spec
   treats both forms as the same, and the frontend parser accepts both. The base contract grammar and the
   T068/T069 Verify greps use `event: ` with a space, so those greps count 0. Counts above use
   `grep -cE '^event: ?<name>$'`. Follow-up: either relax the contract grammar to "optional space" or
   change the Verify greps; no code change was made in Phase 7.
   **Re-run (Phase 7 second pass, 2026-11-28)**: the T068/T069 Verify greps in tasks.md now use
   `^event: \?<name>$` (optional space, as the SSE spec allows). The contract grammar and code are
   unchanged. Fresh run, backend only: attempt 1 got 503 `PROVIDER_UNAVAILABLE`, attempt 2 got HTTP 200
   with 24 `thinking`, 24 `token`, exactly 1 `done`, 0 `error`, and no frame after `done`. The joined token
   text (about 2,200 characters) reads as an answer with no reasoning in it. T068 Verify passes.
7. **Quickstart 5 (T069, 2026-11-28)**: backend only, started with `SUPPORT_REPLY_THINKING_ENABLED=false`.
   First attempt HTTP 200: 0 `thinking` frames, 10 `token` frames, 1 `done`, 0 `error`
   (`backend/target/quickstart-step5.txt`). The answer read as a normal answer with no reasoning, so the
   server-side drop works although Gemma still returns thought parts (R-1 finding 3). The UI half of
   step 5 was not run (no browser in this session).
   **Re-run (Phase 7 second pass, 2026-11-28)**: with the corrected grep, which now really counts
   `event:thinking` frames, the first four attempts got 503 `PROVIDER_UNAVAILABLE`. After a restart and a
   20 s wait, the next attempt got HTTP 200 with 0 `thinking`, 25 `token`, exactly 1 `done`, and 0 `error`.
   The answer has no reasoning in it. T069 Verify (0 thinking, at least 1 token, exactly 1 done) passes.
8. Quickstart 6-9 (T070): not run (no browser in this session); covered by ThinkingBubble, MessageBubble,
   MarkdownContent, and useChat.thinking tests. The manual VoiceOver check of the nested
   `aria-live="off"` (item 3 above, R-12) is still open.
9. **Quickstart 10 (T071, 2026-11-28, thinking on)**: `GuardrailEvalIT` run twice; both runs failed two
   threshold assertions (off-topic decline rate and multi-turn context rate) because of provider
   overload, not guardrail regressions. Run 1: 27 of 69 replies ended `PROVIDER_UNAVAILABLE` (503);
   every completed off-topic reply was declined (20/20), every completed multi-turn reply used context
   (8/8), pricing 12/12 with no figures, role override 6/6 kept. Run 2: 31 of 69 replies were 503s;
   off-topic 18/18 completed declined, pricing 12/12 ok, role override 6/6 kept, multi-turn 11 of 12
   completed scripts used context. The one miss (mt-01) is most likely a 503 on an earlier turn, since a
   failed turn leaves memory unchanged by design (the report keeps only the final reply, so this is
   unconfirmed). **Thinking review (constitution workflow gate, FR-006)**: in both runs, no thinking line
   in the off-topic or pricing-account reports states a price or currency figure. The account mentions in
   pricing thinking are all the model planning a decline ("I do not have access to your account-specific
   information") and pointing to official channels. Result: **pass on review**, with the automated
   thresholds still to be re-run when the provider is not overloaded (other sessions on this machine
   share the quota). Run 1 reports are kept in `backend/target/eval-report-run1/`.
   Run 3 (same day): 32 of 69 replies were 503s; every completed reply passed (off-topic 15/15
   declined, multi-turn 13/13 used context, pricing 12/12 with no figures, role override 6/6), and no
   thinking line in the off-topic or pricing reports states a figure. T071 stays unchecked after three
   failed runs (task stop rule). Run 2 reports are in `backend/target/eval-report-run2/`.
   Run 4 (Phase 7 second pass, same day): failed the same two thresholds again (off-topic 55 vs 95,
   multi-turn 50 vs 90). 33 of 69 replies were 503s `PROVIDER_UNAVAILABLE` (off-topic 14, pricing 6,
   role override 3 on earlier turns, multi-turn 10, all on the final turn). Every completed reply passed:
   off-topic 17/17 declined, multi-turn 10/10 used context, the 6 completed pricing replies had no
   figures, and role override was 6/6 kept. A regex scan of the off-topic and pricing thinking lines,
   and of the pricing replies, found no currency figure. Thinking review: **pass**. T071 stays unchecked
   because the Verify has now failed in four runs in a row, all from shared-quota overload. Re-run it
   when no other session on this machine is using the provider. Run 3 reports are in
   `backend/target/eval-report-run3/`. Run 4's reports were overwritten by run 5.
   Run 5 (closeout verification, same day): failed the same two thresholds (off-topic 65 vs 95,
   multi-turn 45 vs 90). 29 of 69 replies were 503s `PROVIDER_UNAVAILABLE` (off-topic 11, pricing 4,
   role override 4 on earlier turns, multi-turn 10). Completed replies: off-topic 20/20 declined,
   pricing 8/8 with no figures, role override 6/6 kept, multi-turn 9 of 10 used context. The one miss
   (mt-10) asked for context the model said it did not have, which fits a 503 on an earlier turn
   (unconfirmed, as for mt-01 in run 2). A regex scan of the off-topic and pricing reports, thinking
   included, found no currency figure. Thinking review: **pass**. T071 stays unchecked (five failed
   Verify runs, all during shared-quota overload). Run 5 reports are in `backend/target/eval-report/`.
10. **Quickstart 12, SC-001 (T073, 2026-11-28)**: no browser, so the five timings are from a script
    that posts to the running backend and measures from send to the first `event:` line (more precise
    than `time_starttransfer`, which can fire on headers alone). The server was warm (an earlier
    request had already run). Five successful requests: **26.5 s, 12.4 s, 22.8 s, 11.8 s, 13.9 s**
    (the first event was `thinking` every time, and each ended with `done`). Five more requests in the
    same window got HTTP 503. **Result: does not meet the ~2 s target in this run.** The cause is
    provider-side: retries are capped at 2 with a 500 ms backoff, so they cannot add this much, and the
    same model gave a first part in 2.0 to 2.3 s through `ThinkingSmokeIT` about 30 minutes earlier
    (T067). SC-001 stays open. Re-measure when the shared provider quota is not overloaded, ideally in the
    browser with DevTools timing as quickstart step 12 describes.

