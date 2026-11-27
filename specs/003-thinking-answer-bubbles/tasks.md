---

description: "Task list for feature 003: Thinking and Answer Bubbles"
---

# Tasks: Thinking and Answer Bubbles

Mark each task [X] immediately after its Verify command passes. Never mark a task without running its Verify command.

**Input**: Design documents from `specs/003-thinking-answer-bubbles/` (plan.md, spec.md, research.md,
data-model.md, contracts/sse-thinking-event.md, quickstart.md)

**Prerequisites**: plan.md and spec.md (required). research.md (R-1 to R-14), data-model.md, and
contracts/ were used for every task below.

**Tests**: Requested (tests first). In every test-writing task, the Verify command is **expected to
FAIL** (a compile error or a red test) until the implementation task that follows it. A task marked
"regression guard" is the exception: its Verify is expected to PASS at once, and it says so.

**Organization**: Setup, Foundational, then one phase per user story in priority order (US1 P1,
US2 P1, US3 P2, US4 P2), then Polish.

## Format: `- [ ] T### [P?] [US#?] Description in <path>. Verify: <command>`

- **[P]**: can run in parallel (different files, no dependency on an unfinished task).
- **[US#]**: the user story the task belongs to (user-story phases only).
- Indented "Details" bullets under a task are part of that task.
- "(only if mode=tags)": do this task only when T007 set `support.reply.thinking.mode=tags`.
  When mode=native, mark it `[X]` with the note "skipped: mode=native (T007)" and do not create
  its file.

## Rules for the executor

- Run every command from the repository root (`/Users/hnai/Desktop/caramel-ai-support-chat`) unless
  the Verify command starts with `cd`.
- Never print, echo, or log `GOOGLE_API_KEY`. Never log thinking text or answer text from
  production code (Constitution II, FR-004).
- Do not run `git commit`, `git push`, `git checkout`, or change branches. The run harness commits.
- Never stop processes or free ports you did not start. If port 8082 or 5173 is busy, wait and
  retry for up to 10 minutes. If it is still busy, record "skipped: port busy" in the task and move on.
- Maven compiles all test sources before it runs any test. A compile error in any test file makes
  every backend Verify fail. That is expected between a test task and its implementation task.
- Shared backend test helpers. Define these as `private static` methods inside each test class that
  needs them (do not create a shared helper file):

  ```java
  // answer part (no isThought metadata)
  static ChatResponse answer(String text) {
      return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
  }
  // thought part, as the Google GenAI starter marks it (research R-2)
  static Generation thoughtGeneration(String text) {
      return new Generation(AssistantMessage.builder()
              .content(text).properties(Map.of("isThought", true)).build());
  }
  static ChatResponse thought(String text) {
      return new ChatResponse(List.of(thoughtGeneration(text)));
  }
  ```

  `GoogleGenAiChatOptions` is `org.springframework.ai.google.genai.GoogleGenAiChatOptions`.
- Frontend hook tests mock `streamChat` exactly as `frontend/tests/hooks/useChat.stream.test.tsx`
  does (`vi.mock('../../src/api/chatClient', ...)` with `streamChat: vi.fn()`). Copy that pattern.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: confirm where you are, add the Markdown dependencies, and add the thinking
configuration properties.

- [X] T001 Confirm the current git branch and a clean or known working tree, without changing anything, in the repository root (no file changes). Verify: `git branch --show-current && git status --short`
  - Details: any branch name is acceptable (the harness manages branches; the spec names
    `003-thinking-answer-bubbles` but no branch was created). Do not create or switch branches.
- [X] T002 [P] Add `react-markdown@^10.1.0` and `remark-gfm@^4.0.1` as runtime dependencies in frontend/package.json by running `cd frontend && npm install react-markdown@^10.1.0 remark-gfm@^4.0.1`. Verify: `cd frontend && npm ls react-markdown remark-gfm`
  - Details: do not add `rehype-raw` or any other HTML plugin (research R-11, FR-019).
- [X] T003 [P] Write the property-binding test in backend/src/test/java/ai/caramel/support/config/ThinkingPropertiesTest.java (expected to FAIL to compile until T004). Verify: `cd backend && mvn -q -B test -Dtest=ThinkingPropertiesTest`
  - Details: bind with
    `new Binder(new MapConfigurationPropertySource(map)).bindOrCreate("support", SupportProperties.class)`.
    Three tests:
    1. `defaultsAreEnabledAndNative`: empty map gives `reply().thinking().enabled() == true` and
       `reply().thinking().mode() == SupportProperties.ThinkingMode.NATIVE`.
    2. `bindsDisabledAndTags`: `support.reply.thinking.enabled=false` and
       `support.reply.thinking.mode=tags` give `false` and `TAGS`.
    3. `unknownModeFailsToBind`: `support.reply.thinking.mode=bogus` throws
       `org.springframework.boot.context.properties.bind.BindException` ("An unknown value fails
       startup", data-model.md).
- [X] T004 Add the thinking settings to `SupportProperties.Reply` in backend/src/main/java/ai/caramel/support/config/SupportProperties.java. Verify: `cd backend && mvn -q -B -DskipTests compile`
  - Details: exact shape:
    ```java
    public record Reply(
            @NotNull @DefaultValue("30s") Duration firstTokenTimeout,
            @NotNull @DefaultValue("60s") Duration deadline,
            @Valid @DefaultValue Thinking thinking) {}

    /** Thinking switch and route (spec FR-005, research R-4, R-8). */
    public record Thinking(
            @DefaultValue("true") boolean enabled,
            @NotNull @DefaultValue("native") ThinkingMode mode) {}

    public enum ThinkingMode { NATIVE, TAGS }
    ```
    Rules from data-model.md: `support.reply.thinking.enabled` "boolean, default `true`";
    `support.reply.thinking.mode` "enum `native` / `tags`, default `native`. An unknown value fails startup."
- [X] T005 Update the test settings builder for the new `Reply` constructor in backend/src/test/java/ai/caramel/support/TestSettings.java. Verify: `cd backend && mvn -q -B test -Dtest=ThinkingPropertiesTest`
  - Details: `withReplyLimits(firstToken, deadline)` passes
    `new SupportProperties.Thinking(true, SupportProperties.ThinkingMode.NATIVE)`. Add
    `public static SupportProperties withThinking(boolean enabled, SupportProperties.ThinkingMode mode)`
    that uses 30 s and 60 s deadlines. Keep `defaults()` unchanged in meaning.
- [X] T006 Set the model and thinking properties in backend/src/main/resources/application.properties. Verify: `cd backend && mvn -q -B test -Dtest='ThinkingPropertiesTest,MemoryWindowTest' && grep -n "include-thoughts\|max-output-tokens\|support.reply.thinking" src/main/resources/application.properties`
  - Details (research R-5): change `spring.ai.google.genai.chat.max-output-tokens=1024` to `2048`; add
    `spring.ai.google.genai.chat.include-thoughts=true`, `support.reply.thinking.enabled=true`, and
    `support.reply.thinking.mode=native` (T007 may change the last line). Do not add
    `thinking-budget` or `thinking-level` (R-1 finding 4: HTTP 400).

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: settle the route (spike R-1), update the contract first (FR-030), and add the
`thinking` event end to end on the wire: backend `ChatEvent.Thinking` and SSE mapping, frontend
type and parser. The tag-splitter fallback lives here too, but only when mode=tags.

**⚠️ CRITICAL**: No user-story work starts until this phase is complete.

- [X] T007 Run research spike R-1 (does `gemma-4-26b-a4b-it` return native thought parts?) with backend/src/test/java/ai/caramel/support/live/ThinkingSmokeIT.java and record the outcome in specs/003-thinking-answer-bubbles/research.md. Verify: `cd backend && mvn -B test -Dtest=ThinkingSmokeIT && cat target/eval-report/thinking-spike.txt`
  - Details: the IT already exists; do not change it. Read the
    `thoughts-on max-output-tokens=2048` line of `backend/target/eval-report/thinking-spike.txt`.
    - **Outcome (a) native**: that line (or any successful probe) shows thought parts > 0 and
      answer parts > 0 with finish `STOP`. Keep `support.reply.thinking.mode=native` and
      `spring.ai.google.genai.chat.include-thoughts=true`.
    - **Outcome (b) tags**: every probe that succeeded (no exception) shows 0 thought parts. Set
      `support.reply.thinking.mode=tags` and `spring.ai.google.genai.chat.include-thoughts=false`
      in `backend/src/main/resources/application.properties`, and do T017–T021 and T025.
    - **All probes fail with 503 or 5xx**: that is provider overload (R-1 finding 5). Wait 2
      minutes and re-run, up to 3 runs. If every run still fails, keep outcome (a), which the
      2026-11-28 runs verified, and say so in research.md.
  - Record the result in research.md, set support.reply.thinking.mode, and skip the T017–T021 and T025 tag-splitter tasks if mode=native.
    Add a dated line under "R-1" in research.md with the counts, finish reasons, and the chosen
    mode. Write only counts and status codes, never model text.
- [X] T008 [P] Merge the `thinking` event into the base SSE contract in specs/001-tech-support-chat/contracts/sse-events.md. Verify: `grep -nF "*( thinking / token ) ( done / error )" specs/001-tech-support-chat/contracts/sse-events.md && grep -n "support.reply.thinking.enabled" specs/001-tech-support-chat/contracts/sse-events.md`
  - Details: apply the first row of "Required edits to the base documents" in
    `specs/003-thinking-answer-bubbles/contracts/sse-thinking-event.md`: replace the grammar with
    `stream = *( thinking / token ) ( done / error )`; add a `### thinking` section (data is a JSON
    string; may appear before and between `token` events, never after `done`/`error`; absent when
    `support.reply.thinking.enabled=false`); add the server rule "thinking is never written to
    memory, never sent back to the model, never logged"; add the client rule "`thinking` never
    changes answer text, status, or retry rules"; add the "Thinking, then the answer" example.
- [X] T009 [P] Update the `200` response description in specs/001-tech-support-chat/contracts/chat-api.openapi.yaml. Verify: `grep -nF "(interleaved)" specs/001-tech-support-chat/contracts/chat-api.openapi.yaml`
  - Details: change "Events are `token`, then either `done` or `error`." to "Events are `thinking`
    and `token` (interleaved), then either `done` or `error`."
- [X] T010 [P] Add the stream-events paragraph below the table in Section 8 of 001-prd.md. Verify: `grep -nF "support.reply.thinking.enabled=true" 001-prd.md`
  - Details: add exactly: "The SSE stream carries `token` (answer text), `thinking` (the model's
    reasoning, shown in a separate bubble, never stored in memory, sent only when
    `support.reply.thinking.enabled=true`), and a terminal `done` or `error`. See
    `specs/001-tech-support-chat/contracts/sse-events.md`."
- [X] T011 Add the test `streamsThinkingAsItsOwnEventBeforeTokens` in backend/src/test/java/ai/caramel/support/web/ChatControllerStreamTest.java (expected to FAIL to compile until T012). Verify: `cd backend && mvn -q -B test -Dtest=ChatControllerStreamTest`
  - Details: stub `chatService.stream(any(), any())` to return
    `Flux.just(new ChatEvent.Thinking("a\nb"), new ChatEvent.Token("answer"), new ChatEvent.Done())`.
    Perform the request the same way `streamsTokensThenDoneAsServerSentEvents` does. Assert the body
    contains an `event:thinking` frame whose data is the JSON string `"a\nb"` (escaped newline,
    match the existing assertion style in `newlinesInTokensAreEncodedInsideTheJsonString`), and
    that `body.indexOf("event:thinking") < body.indexOf("event:token")`.
- [X] T012 Add `record Thinking(String text) implements ChatEvent {}` in backend/src/main/java/ai/caramel/support/chat/ChatEvent.java and its `case ChatEvent.Thinking thinking ->` branch in `toSse` in backend/src/main/java/ai/caramel/support/web/ChatController.java. Verify: `cd backend && mvn -q -B test -Dtest=ChatControllerStreamTest`
  - Details: both files change together, because the `switch` in `toSse` must stay exhaustive.
    Encode exactly like `Token`: `objectMapper.writeValueAsString(thinking.text())` with
    `.event("thinking")` (research R-9). Javadoc on `Thinking`: "Reasoning text, in arrival order.
    Never answer text. Never stored in memory." Update the `ChatEvent` interface Javadoc to list
    `thinking`. Do not change `switchOnFirst` (only a first `Failed` becomes HTTP 503).
- [X] T013 [P] Add the thinking types in frontend/src/types/chat.ts. Verify: `cd frontend && npx tsc --noEmit`
  - Details: add `export type ThinkingStatus = 'streaming' | 'done' | 'stopped';`; add
    `| { type: 'thinking'; text: string }` to `ChatEvent`; add optional fields to `ChatMessage`:
    `thinking?: string; thinkingStatus?: ThinkingStatus; thinkingStartedAt?: number; thinkingEndedAt?: number;`
    (data-model.md "ChatMessage"). Update the `ChatEvent` comment to mention `thinking`.
- [X] T014 Add thinking cases in frontend/tests/api/sseParser.test.ts (expected to FAIL until T015). Verify: `cd frontend && npx vitest run tests/api/sseParser.test.ts`
  - Details: four new `it` blocks:
    1. `event: thinking\ndata: "line one\\nline two"\n\n` gives
       `[{ type: 'thinking', text: 'line one\nline two' }]`.
    2. Malformed thinking data (`data: not-json`) gives `[]` (contract client rule 3).
    3. One chunk with thinking, token, thinking, done gives the four events in that order.
    4. A thinking event split across two `push` calls is reassembled.
    Keep the existing "ignores unknown event names" test unchanged.
- [X] T015 Decode the `thinking` event like `token` in frontend/src/api/sseParser.ts. Verify: `cd frontend && npx vitest run tests/api/sseParser.test.ts`
  - Details: add `case 'thinking':` to `parseEvent`. Generalise `decodeToken` into
    `decodeText(data, type: 'token' | 'thinking')` that returns `{ type, text }` only when
    `JSON.parse(data)` is a string, else `null`. Update the class comment.
- [X] T016 [P] Create the classifier interface in backend/src/main/java/ai/caramel/support/chat/ReplyPartClassifier.java. Verify: `cd backend && mvn -q -B -DskipTests compile`
  - Details (research R-8):
    ```java
    public interface ReplyPartClassifier {
        /** Turns provider responses into Thinking and Token events only. Never emits empty text. */
        Flux<ChatEvent> classify(Flux<ChatResponse> responses);
        /** Per-request options, or null for none. Keeps provider classes out of ChatService. */
        ChatOptions.Builder<?> requestOptions(boolean thinkingEnabled);
    }
    ```
    (`org.springframework.ai.chat.prompt.ChatOptions`, `org.springframework.ai.chat.model.ChatResponse`.)
- [X] T017 (skipped: mode=native (T007)) (only if mode=tags) Write the splitter test in backend/src/test/java/ai/caramel/support/chat/ThinkingTagSplitterTest.java (expected to FAIL to compile until T018). Verify: `cd backend && mvn -q -B test -Dtest=ThinkingTagSplitterTest`
  - Details: API under test: `new ThinkingTagSplitter()`, `List<ChatEvent> push(String chunk)`,
    `List<ChatEvent> flush()`. Helper: concatenate all `Thinking` texts and all `Token` texts from
    `push` + `flush` output. Tests:
    1. For every split index `i` in `0..s.length()` of `s = "pre<thinking>reason</thinking>answer"`,
       pushing `s[0,i)` then `s[i,end)` then `flush()` gives Token text `"preanswer"` and Thinking
       text `"reason"`.
    2. A sample of 3-chunk splits (for example every `(i, j)` with `i < j` stepping by 3) gives the same.
    3. No tags: `"plain answer"` gives only Token events.
    4. Unclosed: `"<thinking>never closed"` then `flush()` gives only Thinking `"never closed"`.
    5. Near miss: `"<thin"` then `"g>"` gives Token text `"<thing>"`.
    6. No event has empty text.
- [X] T018 (skipped: mode=native (T007)) (only if mode=tags) Implement the streaming tag state machine in backend/src/main/java/ai/caramel/support/chat/ThinkingTagSplitter.java. Verify: `cd backend && mvn -q -B test -Dtest=ThinkingTagSplitterTest`
  - Details (data-model.md "ThinkingTagSplitter"): fields `boolean inThinking` and
    `StringBuilder pending`. `push`: append the chunk to `pending`, then repeatedly find the awaited
    tag (`<thinking>` when not in thinking, `</thinking>` when in thinking); emit text before it to
    the current channel (`Thinking` or `Token`), drop the tag, flip `inThinking`. When no complete
    tag remains, emit everything except the longest suffix that is a prefix of the awaited tag,
    and keep that suffix in `pending`. `flush()`: emit `pending` to the current channel and clear it.
    Never emit empty text. Not thread-safe; one instance per reply. Package-private class.
- [X] T019 (skipped: mode=native (T007)) (only if mode=tags) Write the tagged classifier test in backend/src/test/java/ai/caramel/support/chat/TaggedThinkingClassifierTest.java (expected to FAIL to compile until T020). Verify: `cd backend && mvn -q -B test -Dtest=TaggedThinkingClassifierTest`
  - Details: (1) parts marked `isThought=true` are dropped; (2) `answer("a<think")`,
    `answer("ing>r</thinking>b")` give Token `"a"`, Thinking `"r"`, Token `"b"` (concatenate per
    type); (3) an unclosed tag at the end is flushed as Thinking; (4) two subscriptions to
    `classify` do not share splitter state; (5) `requestOptions(true)` and `requestOptions(false)`
    both build a `GoogleGenAiChatOptions` with `getIncludeThoughts() == false`.
- [X] T020 (skipped: mode=native (T007)) (only if mode=tags) Implement the fallback classifier in backend/src/main/java/ai/caramel/support/chat/TaggedThinkingClassifier.java. Verify: `cd backend && mvn -q -B test -Dtest=TaggedThinkingClassifierTest`
  - Details: `public final class TaggedThinkingClassifier implements ReplyPartClassifier`.
    `classify`: `Flux.defer(() -> { var splitter = new ThinkingTagSplitter(); return responses
    .flatMapIterable(results, null-safe) .filter(not isThought) .map(text) .filter(non-empty)
    .concatMapIterable(splitter::push) .concatWith(Flux.defer(() -> Flux.fromIterable(splitter.flush()))); })`.
    `requestOptions(any)` returns `GoogleGenAiChatOptions.builder().includeThoughts(false)`.
- [X] T021 [P] (skipped: mode=native (T007)) (only if mode=tags) Write the tag instruction in backend/src/main/resources/prompts/thinking-tags.st. Verify: `test -s backend/src/main/resources/prompts/thinking-tags.st && grep -c "<thinking>" backend/src/main/resources/prompts/thinking-tags.st`
  - Details: two or three sentences: put your reasoning first, inside one `<thinking>...</thinking>`
    block, then write the answer after the closing tag; the reasoning must follow the same rules as
    the answer (no invented account data, pricing, or policies; no credentials). Do not use `{` or
    `}` (the system prompt is rendered as a template).

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Phase 3: User Story 1 - See the Thinking Separately from the Answer (Priority: P1) 🎯 MVP

**Goal**: thinking streams as its own event into a separate, collapsible, accessible bubble above
the answer; memory holds only the question and the answer.

**Independent Test**: with thinking enabled, send one in-scope question. The thinking bubble
appears and fills, collapses with "Thought for N seconds" when the answer starts, the answer
streams into a separate bubble, and the toggle works with click, Enter, and Space with correct
`aria-expanded`/`aria-controls`.

### Backend

- [X] T022 [P] [US1] Write the native classifier test in backend/src/test/java/ai/caramel/support/chat/NativeThoughtClassifierTest.java (expected to FAIL to compile until T023). Verify: `cd backend && mvn -q -B test -Dtest=NativeThoughtClassifierTest`
  - Details: tests on `new NativeThoughtClassifier().classify(Flux...)` with `StepVerifier`:
    1. One `ChatResponse` holding `thoughtGeneration("t")` and `new Generation(new AssistantMessage("a"))`
       gives `Thinking("t")`, then `Token("a")`.
    2. Separate responses `thought("t1")`, `answer("a1")`, `thought("t2")` give
       `Thinking("t1")`, `Token("a1")`, `Thinking("t2")` (thinking after the answer stays Thinking).
    3. Empty-text and null-text parts are skipped (`answer("")` gives nothing).
    4. A `ChatResponse` with an empty results list gives nothing and does not throw.
- [X] T023 [US1] Implement `classify` in backend/src/main/java/ai/caramel/support/chat/NativeThoughtClassifier.java. Verify: `cd backend && mvn -q -B test -Dtest=NativeThoughtClassifierTest`
  - Details: `public final class NativeThoughtClassifier implements ReplyPartClassifier` with a public
    no-arg constructor (not a `@Component`; T031 creates the bean). `classify`:
    `responses.flatMapIterable(r -> r.getResults() == null ? List.of() : r.getResults())`, then for
    each `Generation`: skip if `getOutput()` is null or its text is null or empty; emit
    `new ChatEvent.Thinking(text)` when
    `Boolean.TRUE.equals(generation.getOutput().getMetadata().get("isThought"))`, else
    `new ChatEvent.Token(text)` (research R-2). `requestOptions(boolean)` returns `null` for now (T042
    changes it).
- [X] T024 [US1] Write the service routing and memory tests in backend/src/test/java/ai/caramel/support/chat/ChatServiceThinkingTest.java (expected to FAIL to compile until T030). Verify: `cd backend && mvn -q -B test -Dtest=ChatServiceThinkingTest`
  - Details: fixture: `chatModel = mock(ChatModel.class)`;
    `when(chatModel.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build())` (research R-4:
    not the generic `ChatOptions`); `memory = MessageWindowChatMemory.builder().maxMessages(40).build()`;
    `ChatClient client = ChatClient.builder(chatModel).defaultSystem("SYSTEM").build()` (no advisor).
    Helper `ChatService newService(SupportProperties props, ReplyPartClassifier classifier)` that calls
    `new ChatService(client, memory, new ChatErrorMapper(), registry, classifier, props)` with
    `registry = new ConversationRegistry(Clock.systemUTC())`. Default: `TestSettings.defaults()` and
    `new NativeThoughtClassifier()`. Tests:
    1. `thoughtAndAnswerInTheSameResponseGiveThinkingThenToken`: one response with a thought and an
       answer generation gives `Thinking`, `Token`, `Done`.
    2. `thoughtAndAnswerInSeparateResponsesKeepTheirOrder`.
    3. `thinkingAfterTheAnswerStaysThinking`.
    4. `memoryHoldsOnlyTheQuestionAndTheAnswer`: model returns `thought("SECRET-REASONING")`,
       `answer("The ")`, `answer("answer")`. After `blockLast()`, memory is exactly two messages:
       a `UserMessage` with text `"q"` and an `AssistantMessage` with text `"The answer"`; no
       message text contains `"SECRET-REASONING"` (FR-004, SC-002).
    5. `thinkingOnlyReplyEndsWithDoneAndWritesNothing`: only `thought("x")` gives `Thinking`, `Done`
       and memory stays empty (research R-10).
    6. `historyIsSentWithoutThinking`: turn 1 returns `thought("T1")` + `answer("a1")`, turn 2 returns
       `answer("a2")` (use `thenReturn(first, second)`). Capture both `Prompt`s with an
       `ArgumentCaptor`. The second prompt's instruction texts are exactly
       `["SYSTEM", "q1", "a1", "q2"]` and none contains `"T1"`.
- [X] T025 [US1] (skipped: mode=native (T007)) (only if mode=tags) Add `tagsModeGivesTheSameEventAndMemoryGuarantees` in backend/src/test/java/ai/caramel/support/chat/ChatServiceThinkingTest.java (expected to FAIL until T030). Verify: `cd backend && mvn -q -B test -Dtest=ChatServiceThinkingTest`
  - Details: use `newService(TestSettings.withThinking(true, ThinkingMode.TAGS), new TaggedThinkingClassifier())`.
    Model returns `answer("<thinking>why</thinking>")`, `answer("because")`. Events: `Thinking("why")`,
    `Token("because")`, `Done`. Memory is exactly `["q", "because"]`.
- [X] T026 [P] [US1] Update the existing stream test for the memory refactor in backend/src/test/java/ai/caramel/support/chat/ChatServiceStreamTest.java (expected to FAIL to compile until T030). Verify: `cd backend && mvn -q -B test -Dtest=ChatServiceStreamTest`
  - Details: remove the `MessageChatMemoryAdvisor` import and `.defaultAdvisors(...)`; mock
    `getOptions()` with `GoogleGenAiChatOptions.builder().build()`; construct
    `new ChatService(client, memory, new ChatErrorMapper(), new ConversationRegistry(Clock.systemUTC()), new NativeThoughtClassifier(), TestSettings.defaults())`.
    Keep all three existing tests and their assertions unchanged (SC-003).
- [X] T027 [P] [US1] Update the existing failure test for the memory refactor in backend/src/test/java/ai/caramel/support/chat/ChatServiceFailureTest.java (expected to FAIL to compile until T030). Verify: `cd backend && mvn -q -B test -Dtest=ChatServiceFailureTest`
  - Details: same constructor, options, and advisor changes as T026, keeping
    `TestSettings.withReplyLimits(Duration.ofMillis(300), Duration.ofMillis(1000))`. Keep every
    existing test. Change the Javadoc of `failedTurnLeavesMemoryAsItWasBeforeTheTurn` to say memory
    is unchanged because a failed turn writes nothing (research R-3), not because it is restored.
    Add `timedOutTurnLeavesMemoryAsItWasBeforeTheTurn`: turn 1 `answer("first answer")`, turn 2
    a silent `Sinks` flux; after turn 2 ends with `TIMEOUT`, memory is exactly
    `["first question", "first answer"]` (FR-029).
- [X] T028 [P] [US1] Update the memory window test so memory is written by the service in backend/src/test/java/ai/caramel/support/chat/MemoryWindowTest.java (expected to FAIL until T031). Verify: `cd backend && mvn -q -B test -Dtest=MemoryWindowTest`
  - Details: mock `getOptions()` with `GoogleGenAiChatOptions.builder().build()`. Change the stub to
    `thenAnswer(inv -> Flux.just(thought("REASONING"), answer("ok")))` (a fresh flux per call). Keep
    both tests and their assertions; add to each `assertThat(texts).noneMatch(t -> t.contains("REASONING"))`.
    In `firstTurnStaysInTheWindowAfterTwelveTurns` also assert `texts.subList(0, 2)` equals
    `["question 1", "ok"]` (whole turns of user + answer).
- [X] T029 [P] [US1] Update the isolation test so memory is written by the service in backend/src/test/java/ai/caramel/support/chat/ConversationIsolationTest.java (expected to FAIL until T031). Verify: `cd backend && mvn -q -B test -Dtest=ConversationIsolationTest`
  - Details: mock `getOptions()` with `GoogleGenAiChatOptions.builder().build()`. Stub the two calls
    as `Flux.just(thought("thought-from-a"), answer("reply-from-a"))` and
    `Flux.just(thought("thought-from-b"), answer("reply-from-b"))`. Keep the existing assertions; add
    that nothing sent for the second conversation contains `"thought-from-a"`, and that
    `chatMemory.get(second)` texts are exactly `["beta-question", "reply-from-b"]`.
- [X] T030 [US1] Rewrite `ChatService.stream` to use `.stream().chatResponse()`, the classifier, and a service-written memory commit in backend/src/main/java/ai/caramel/support/chat/ChatService.java. Verify: `cd backend && mvn -q -B test -Dtest='ChatServiceThinkingTest,ChatServiceStreamTest,ChatServiceFailureTest,NativeThoughtClassifierTest'`
  - Details: constructor
    `ChatService(ChatClient chatClient, ChatMemory chatMemory, ChatErrorMapper errorMapper, ConversationRegistry conversations, ReplyPartClassifier classifier, SupportProperties properties)`.
    Shape (plan "ChatService.stream shape"):
    ```java
    if (!conversations.tryBeginTurn(conversationId)) throw new ConversationBusyException();
    return Flux.defer(() -> {
        List<Message> history = chatMemory.get(conversationId);
        StringBuilder answer = new StringBuilder();
        var spec = chatClient.prompt().messages(history).user(message);
        Flux<ChatEvent> events = classifier.classify(spec.stream().chatResponse())
                // T044 adds the disabled-thinking filter HERE, before the timeouts.
                .doOnNext(e -> { if (e instanceof ChatEvent.Token t) answer.append(t.text()); })
                .timeout(Mono.delay(replyLimits.firstTokenTimeout()), ignored -> Mono.never())
                .takeUntilOther(Mono.delay(replyLimits.deadline())
                        .then(Mono.error(() -> new ChatFailureException(ChatErrorCode.TIMEOUT))));
        return events
                .concatWith(Mono.<ChatEvent>fromRunnable(() -> {
                    String text = answer.toString();
                    if (!text.isBlank()) {   // T059 wraps this write in conversations.commitTurn
                        chatMemory.add(conversationId, List.of(new UserMessage(message),
                                AssistantMessage.builder().content(text).build()));
                    }
                }))
                .concatWith(Flux.just(new ChatEvent.Done()))
                .onErrorResume(error -> Flux.just(new ChatEvent.Failed(errorMapper.map(error))));
    })
    .doOnSubscribe(s -> conversations.attachTurn(conversationId, s::cancel))
    .doOnTerminate(() -> conversations.endTurn(conversationId))
    .doOnCancel(() -> conversations.endTurn(conversationId));
    ```
    Delete `restoreMemory`, the `memoryBeforeTurn` snapshot, and the `.advisors(...)` call. The
    timeout operators must be created inside `Flux.defer` (needed for virtual-time tests later).
    Keep `clear()` order: `conversations.remove(id)` then `chatMemory.clear(id)`; update its Javadoc
    (no restore any more). Add no logging (R-14). Update the class and method Javadoc.
- [X] T031 [US1] Remove `MessageChatMemoryAdvisor` and add the `ReplyPartClassifier` bean chosen by mode in backend/src/main/java/ai/caramel/support/config/ChatClientConfig.java. Verify: `cd backend && mvn -q -B test -Dtest='MemoryWindowTest,ConversationIsolationTest,ClearConversationTest,ConversationBusyTest,StreamingFlushTest,ApiKeyLeakTest'`
  - Details:
    ```java
    @Bean
    ReplyPartClassifier replyPartClassifier(SupportProperties properties) {
        return switch (properties.reply().thinking().mode()) {
            case NATIVE -> new NativeThoughtClassifier();
            case TAGS -> new TaggedThinkingClassifier();
        };
    }
    ```
    If the tag tasks were skipped (mode=native), write the `TAGS` branch as
    `throw new IllegalStateException("support.reply.thinking.mode=tags is not built (tasks T017-T021 were skipped)");`.
    `supportChatClient(ChatClient.Builder builder, SupportProperties properties, @Value("classpath:prompts/support-system.st") Resource systemPrompt)`:
    `.defaultSystem(...)` only, no `.defaultAdvisors(...)`, no `ChatMemory` parameter. Only when
    mode=tags and T021 was done: also inject `@Value("classpath:prompts/thinking-tags.st") Resource tagsPrompt`
    and pass `systemPrompt.getContentAsString(UTF_8) + "\n\n" + tagsPrompt.getContentAsString(UTF_8)`
    to `defaultSystem(String)`; in native mode the system prompt is unchanged. Update the class Javadoc
    (memory is written by `ChatService`).

### Frontend

- [X] T032 [P] [US1] Write the hook thinking tests in frontend/tests/hooks/useChat.thinking.test.tsx (expected to FAIL until T033). Verify: `cd frontend && npx vitest run tests/hooks/useChat.thinking.test.tsx`
  - Details: mock `streamChat` as in `useChat.stream.test.tsx`; control time with
    `vi.spyOn(Date, 'now')`. Inside `describe('useChat thinking')`:
    1. `appends thinking chunks into thinking, never into content`: events thinking "A", thinking
       "B", token "x", done gives `thinking === 'AB'`, `content === 'x'`, status `complete`.
    2. `starts thinking on the first thinking event`: after one thinking event (gate the stream with
       a promise), `thinkingStatus === 'streaming'`, `thinkingStartedAt` equals the mocked
       `Date.now()`, and `phase === 'streaming'`.
    3. `first token finishes thinking`: thinking at t=1000, token at t=4000 gives
       `thinkingStatus === 'done'` and `thinkingEndedAt === 4000`.
    4. `late thinking appends without changing status or end time`: thinking "A", token "x",
       thinking "Z", done gives `thinking === 'AZ'`, status `done`, `thinkingEndedAt` unchanged,
       `content === 'x'`.
- [X] T033 [US1] Handle `thinking` events and the first token in the `onEvent` callback of `runReply` in frontend/src/hooks/useChat.ts. Verify: `cd frontend && npx vitest run tests/hooks/useChat.thinking.test.tsx tests/hooks/useChat.stream.test.tsx`
  - Details (research R-13):
    - `thinking`: `setPhase('streaming')`; patch
      `thinking: (m.thinking ?? '') + event.text`, `thinkingStatus: m.thinkingStatus ?? 'streaming'`,
      `thinkingStartedAt: m.thinkingStartedAt ?? Date.now()`. If status is already `done`, only text changes.
    - `token`: as today, plus when `m.thinkingStatus === 'streaming'` set `thinkingStatus: 'done'`
      and `thinkingEndedAt: Date.now()`.
    - Do not change `done`, `error`, `fail`, or `retry` yet (T062 does).
- [X] T034 [P] [US1] Write the thinking bubble tests in frontend/tests/components/ThinkingBubble.test.tsx (expected to FAIL until T035). Verify: `cd frontend && npx vitest run tests/components/ThinkingBubble.test.tsx`
  - Details: component `ThinkingBubble({ text, status, startedAt, endedAt })` with
    `status: ThinkingStatus`. Use `render`, `screen`, and `userEvent`. Tests:
    1. While `status='streaming'`: the toggle button reads "Thinking…" (U+2026), has
       `aria-expanded="true"`, and the region (found by the id in `aria-controls`) is visible and
       contains the text.
    2. Rerender with `status='done'`, `startedAt=1000`, `endedAt=4000`: the label is
       "Thought for 3 seconds", `aria-expanded="false"`, and the region has the `hidden` attribute.
    3. `endedAt - startedAt = 400` gives "Thought for 1 second" (minimum 1, singular).
    4. `status='stopped'` gives "Stopped".
    5. Click, `{Enter}`, and space each toggle; `aria-expanded` always matches region visibility.
    6. A manual toggle while streaming blocks the automatic collapse: collapse then expand by hand
       while streaming, rerender with `done`, the region stays visible.
    7. Collapse by hand while streaming, rerender with `done`: stays collapsed.
    8. The root `section` has `aria-live="off"`.
    9. Text `"<b>x</b> **y**\nline2"` appears literally (no `b` or `strong` element), and the line
       break is kept in the text content (FR-009).
- [X] T035 [US1] Implement the thinking bubble in frontend/src/components/ThinkingBubble.tsx. Verify: `cd frontend && npx vitest run tests/components/ThinkingBubble.test.tsx`
  - Details (research R-12): markup
    `<section className="thinking" data-status={status} aria-live="off">`
    `<button type="button" className="thinking__toggle" aria-expanded={expanded} aria-controls={regionId} onClick={toggle}>{label}</button>`
    `<div id={regionId} className="thinking__text" hidden={!expanded}>{text}</div></section>`.
    `regionId` from `useId()`. `expanded` state starts as `status === 'streaming'`. A `userToggled`
    ref is set on every manual toggle. A `useEffect` on `status`: when it changes away from
    `'streaming'` and `userToggled.current` is false, set `expanded` to false. Label:
    `streaming` gives "Thinking…"; `done` gives `Thought for ${n} second${n === 1 ? '' : 's'}` with
    `n = Math.max(1, Math.round(((endedAt ?? 0) - (startedAt ?? 0)) / 1000))`; `stopped` gives "Stopped".
    Render `text` as a plain text node only. No `dangerouslySetInnerHTML`, no Markdown.
- [X] T036 [US1] Add auto-scroll tests in frontend/tests/components/ThinkingBubble.test.tsx (expected to FAIL until T037). Verify: `cd frontend && npx vitest run tests/components/ThinkingBubble.test.tsx -t "scroll"`
  - Details: jsdom has no layout, so on the region element define `scrollHeight` (500) and
    `clientHeight` (100) with `Object.defineProperty(..., { configurable: true, value })`, and a
    `scrollTop` getter/setter backed by a local variable. Test 1 `keeps the newest text in view`:
    scrollTop 400, rerender streaming with longer text, scrollTop becomes 500. Test 2
    `stops following after the customer scrolls up`: set scrollTop 0, `fireEvent.scroll(region)`,
    rerender with longer text, scrollTop stays 0 (FR-014).
- [X] T037 [US1] Implement auto-scroll in frontend/src/components/ThinkingBubble.tsx. Verify: `cd frontend && npx vitest run tests/components/ThinkingBubble.test.tsx`
  - Details: `regionRef` on the region; `pinned` ref starts `true`; `onScroll` sets
    `pinned.current = el.scrollHeight - el.scrollTop - el.clientHeight <= 8`. A `useLayoutEffect` on
    `[text]`: if `status === 'streaming' && expanded && pinned.current`, set
    `el.scrollTop = el.scrollHeight`.
- [X] T038 [P] [US1] Add the thinking bubble styles in frontend/src/styles.css. Verify: `cd frontend && npm run build`
  - Details: `.thinking` looks clearly different from the answer (FR-008): muted background, smaller
    or secondary text colour, a left border or dashed outline, margin below it. `.thinking__toggle`:
    a text-style button that keeps the existing visible focus ring. `.thinking__text`:
    `white-space: pre-wrap; overflow: auto; max-height: 22.5em; max-height: 15lh;` (FR-014, fallback first).
- [X] T039 [P] [US1] Write the message bubble composition tests in frontend/tests/components/MessageBubble.test.tsx (expected to FAIL until T040). Verify: `cd frontend && npx vitest run tests/components/MessageBubble.test.tsx`
  - Details: render `MessageBubble` with an assistant `ChatMessage`. Tests:
    1. `thinking: 'reasoning'`, `thinkingStatus: 'done'`, content `'answer'`, status `complete`:
       `.thinking` exists and comes before `.bubble__text` in document order
       (`a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING`), both inside the same `article`.
    2. Status `streaming`, content `''`, `thinking: 'reasoning'`, `thinkingStatus: 'streaming'`:
       no `.bubble__text` element (only one streaming indicator, spec clarification 1).
    3. Status `streaming`, content `'A'`, thinking present: `.bubble__text` exists.
    4. No `thinking` field: no `.thinking` element.
- [X] T040 [US1] Compose the thinking bubble above the answer in frontend/src/components/MessageBubble.tsx. Verify: `cd frontend && npx vitest run tests/components/MessageBubble.test.tsx tests/components/ThinkingBubble.test.tsx`
  - Details: `const hasThinking = message.role === 'assistant' && Boolean(message.thinking);`
    (T046 tightens this). `const hideAnswerBody = message.status === 'streaming' && message.content === '' && hasThinking;`
    Render, after the header: `{hasThinking && <ThinkingBubble text={message.thinking!} status={message.thinkingStatus ?? 'streaming'} startedAt={message.thinkingStartedAt} endedAt={message.thinkingEndedAt} />}`.
    Wrap the existing answer `<p className="bubble__text">` condition with `!hideAnswerBody &&`.
    Leave the interrupted note, `ErrorBanner`, and Retry unchanged.

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Phase 4: User Story 2 - No Thinking Available (Priority: P1)

**Goal**: with the switch off, no thinking is requested or sent; with no or blank thinking, no
bubble or placeholder appears and the chat behaves as in 001.

**Independent Test**: with `support.reply.thinking.enabled=false`, the stream has zero `thinking`
events and the UI shows no thinking bubble. With thinking on and only whitespace thinking, no
bubble appears.

- [X] T041 [US2] Add request-option tests in backend/src/test/java/ai/caramel/support/chat/NativeThoughtClassifierTest.java (expected to FAIL until T042). Verify: `cd backend && mvn -q -B test -Dtest=NativeThoughtClassifierTest`
  - Details: `requestOptions(false)` is not null and `.build()` is a `GoogleGenAiChatOptions` with
    `getIncludeThoughts() == Boolean.FALSE`; `requestOptions(true)` is `null` (R-8).
- [X] T042 [US2] Return `GoogleGenAiChatOptions.builder().includeThoughts(false)` from `requestOptions(false)` in backend/src/main/java/ai/caramel/support/chat/NativeThoughtClassifier.java. Verify: `cd backend && mvn -q -B test -Dtest=NativeThoughtClassifierTest`
- [X] T043 [US2] Add the disabled-switch tests in backend/src/test/java/ai/caramel/support/chat/ChatServiceThinkingTest.java (expected to FAIL until T044). Verify: `cd backend && mvn -q -B test -Dtest=ChatServiceThinkingTest`
  - Details: use `newService(TestSettings.withThinking(false, ThinkingMode.NATIVE), new NativeThoughtClassifier())`.
    1. `disabledThinkingEmitsNoThinkingEvents`: model returns `thought("t")`, `answer("a")`,
       `thought("t2")`; events are exactly `Token("a")`, `Done` (Gemma ignores `includeThoughts=false`,
       R-1 finding 3; SC-005).
    2. `disabledThinkingAsksTheModelForNoThoughts`: capture the `Prompt`;
       `((GoogleGenAiChatOptions) prompt.getOptions()).getIncludeThoughts()` is `false`.
    3. `droppedThoughtDoesNotSatisfyTheFirstOutputLimit`: with
       `StepVerifier.withVirtualTime(() -> service.stream(...))` and the model stubbed with
       `thenAnswer(inv -> Flux.concat(Flux.just(thought("t")), Flux.never()))`,
       `thenAwait(Duration.ofSeconds(31))` gives one `Failed` with code `TIMEOUT` (R-7).
- [X] T044 [US2] Apply the classifier's request options and drop thinking when disabled in backend/src/main/java/ai/caramel/support/chat/ChatService.java. Verify: `cd backend && mvn -q -B test -Dtest='ChatServiceThinkingTest,ChatServiceStreamTest,ChatServiceFailureTest'`
  - Details: store `boolean thinkingEnabled = properties.reply().thinking().enabled()`. Before
    `.stream()`: `ChatOptions.Builder<?> opts = classifier.requestOptions(thinkingEnabled); if (opts != null) spec = spec.options(opts);`.
    Directly after `classifier.classify(...)` and before `doOnNext` and the timeouts:
    `.filter(e -> thinkingEnabled || !(e instanceof ChatEvent.Thinking))` (FR-005, R-4, R-7).
- [X] T045 [P] [US2] Add blank-thinking tests in frontend/tests/components/MessageBubble.test.tsx (expected to FAIL until T046). Verify: `cd frontend && npx vitest run tests/components/MessageBubble.test.tsx`
  - Details: (1) `thinking: '  \n '`, `thinkingStatus: 'streaming'`, status `streaming`, content `''`:
    no `.thinking` element, and `.bubble__text` (the pending indicator) is shown (FR-015, US2-3);
    (2) the same with status `complete` and content `'answer'`: no `.thinking` element.
- [X] T046 [US2] Show the thinking bubble only for non-blank thinking in frontend/src/components/MessageBubble.tsx. Verify: `cd frontend && npx vitest run tests/components/MessageBubble.test.tsx`
  - Details: `const hasThinking = message.role === 'assistant' && (message.thinking?.trim() ?? '') !== '';`

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Phase 5: User Story 3 - Readable Answers (Priority: P2)

**Goal**: assistant answers render as safe GitHub-style Markdown with copyable code blocks; raw
HTML is shown as text; links are restricted and open in a new tab; thinking stays plain text.

**Independent Test**: a fixed answer with every supported element, a link, a code block,
`<img src=x onerror=alert(1)>`, and `<script>alert(1)</script>` renders formatted, Copy copies the
exact code, links have `target="_blank"` and `rel="noopener noreferrer"`, and the DOM has zero
`img` and `script` elements.

- [X] T047 [P] [US3] Write the formatting tests in a `describe('formatting')` block in frontend/tests/components/MarkdownContent.test.tsx (expected to FAIL until T048). Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t "formatting"`
  - Details: component `MarkdownContent({ source }: { source: string })`. Assert: `## Title` gives an
    `h2`; `1. a\n2. b` gives an `ol` with 2 `li`; `- a\n- b` gives a `ul`; a GFM table gives `th`
    and `td` and the `table` sits inside `div.markdown__table-wrap`; `` `x` `` gives inline `code`;
    a fenced block gives `pre > code`; `**b**` gives `strong`; an unclosed fence
    ("```js\nconst a = 1") renders a `pre` without throwing (FR-021).
- [X] T048 [US3] Create the Markdown renderer in frontend/src/components/MarkdownContent.tsx. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t "formatting"`
  - Details: `<div className="markdown"><ReactMarkdown remarkPlugins={[remarkGfm]} components={components}>{source}</ReactMarkdown></div>`
    with `components.table = ({ children }) => <div className="markdown__table-wrap"><table>{children}</table></div>`.
    No `rehype-raw`, no `dangerouslySetInnerHTML` (research R-11).
- [X] T049 [US3] Write the safety tests in a `describe('safety')` block in frontend/tests/components/MarkdownContent.test.tsx (expected to FAIL until T050; the raw-HTML cases may already pass). Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t "safety"`
  - Details (FR-018 to FR-020, SC-004, SC-009):
    1. `[docs](https://example.com/docs)` and `[mail](mailto:help@example.com)` give an `a` with that
       `href`, `target="_blank"`, and `rel="noopener noreferrer"`.
    2. `[x](javascript:alert(1))`, `[d](data:text/html,hi)`, and `[r](/relative/path)` give no `a`
       element, and the link text is visible.
    3. `![alt text](https://example.com/x.png)` gives no `img` and an `a` with text "alt text" and
       that `href`; `![alt](javascript:alert(1))` gives no `img`, no `a`, and visible "alt".
    4. `before <img src=x onerror=alert(1)> after` and `<script>alert(1)</script>` each give zero
       `img` and zero `script` elements, and the literal strings are in `textContent`.
- [X] T050 [US3] Add the safe `a` and `img` overrides in frontend/src/components/MarkdownContent.tsx. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx`
  - Details: helper `isAllowedHref(href?: string)`: `try { return ['http:', 'https:', 'mailto:'].includes(new URL(href ?? '').protocol); } catch { return false; }`
    (relative and empty URLs throw, so they are not allowed). `a`: allowed gives
    `<a href={href} target="_blank" rel="noopener noreferrer">{children}</a>`, otherwise
    `<span>{children}</span>`. `img`: never `<img>`; if `typeof src === 'string' && isAllowedHref(src)`
    render the same safe `<a>` with label `alt || src`, else `<span>{alt}</span>`.
- [X] T051 [US3] Write the Copy tests in a `describe('copy')` block in frontend/tests/components/MarkdownContent.test.tsx (expected to FAIL until T052). Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t "copy"`
  - Details: use `fireEvent.click` (not `userEvent`, whose setup replaces the clipboard). Mock with
    `Object.defineProperty(navigator, 'clipboard', { configurable: true, value: { writeText: vi.fn().mockResolvedValue(undefined) } })`.
    Source "```python\nprint('hi')\nx = 1\n```": clicking the "Copy" button calls `writeText` with
    exactly `"print('hi')\nx = 1"` (no fence, no language, no trailing newline; SC-010), then the
    button reads "Copied". `writeText` rejecting gives "Copy failed". `clipboard` undefined gives
    "Copy failed". The button is a native `button` with `type="button"` (keyboard operable, FR-017).
- [X] T052 [US3] Add the `pre` override with a Copy button in frontend/src/components/MarkdownContent.tsx. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx`
  - Details: a `CodeBlock` component in the same file:
    `<div className="markdown__code"><button type="button" className="markdown__copy" onClick={copy}>{label}</button><pre ref={preRef}>{children}</pre></div>`.
    `copy` reads `preRef.current?.textContent ?? ''`, removes one trailing `\n`, and calls
    `navigator.clipboard?.writeText(text)`. Success sets "Copied", rejection or a missing API sets
    "Copy failed"; reset to "Copy" after 2000 ms with a `setTimeout` cleared on unmount.
    Register it as `components.pre`.
- [X] T053 [P] [US3] Add Markdown composition tests in frontend/tests/components/MessageBubble.test.tsx (expected to FAIL until T054). Verify: `cd frontend && npx vitest run tests/components/MessageBubble.test.tsx`
  - Details: (1) assistant content `'**bold**'` gives a `strong` inside `.bubble__text`; (2) user
    content `'**bold**'` gives no `strong` and the literal `**bold**` text (FR-016); (3) assistant
    `thinking: '**t**'` gives no `strong` inside `.thinking` (FR-009).
- [X] T054 [US3] Render assistant answers with `MarkdownContent` and memoize the bubble in frontend/src/components/MessageBubble.tsx. Verify: `cd frontend && npx vitest run tests/components/MessageBubble.test.tsx && npx tsc --noEmit`
  - Details: the answer wrapper becomes `<div className="bubble__text">` (Markdown produces block
    elements). Assistant: `<MarkdownContent source={message.content} />` then the streaming cursor
    span. User: plain `{message.content}` as today. Export
    `export const MessageBubble = memo(function MessageBubble(...) { ... })` (research R-11 streaming
    note). Check `frontend/src/components/MessageList.tsx` still compiles with the named export.
- [X] T055 [P] [US3] Add Markdown, code block, and table styles in frontend/src/styles.css. Verify: `cd frontend && npm run build`
  - Details: `.markdown pre`, `.markdown__table-wrap { overflow-x: auto; }` (FR-022);
    `.markdown__code { position: relative; }` with `.markdown__copy` at the top right;
    readable spacing for `h1`–`h4`, `ul`, `ol`, `table`, `th`, `td`, inline `code`; keep
    `.bubble__text` from widening the conversation (`min-width: 0; overflow-wrap: anywhere;`).

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Phase 6: User Story 4 - Failures and Actions Keep Working (Priority: P2)

**Goal**: failures, timeouts, cancels, Retry, and New chat behave as in 001 with the new reply
shape; the thinking bubble shows "Stopped" or keeps its finished label; memory stays clean.

**Independent Test**: simulated timeout, provider outage, rate limit, and dropped connection,
during thinking and during the answer, show the 001 message and Retry on the answer bubble, with
"Stopped" or "Thought for N seconds" on the thinking bubble; Retry starts empty; New chat during
thinking clears everything.

- [X] T056 [P] [US4] Write the commit-guard tests in backend/src/test/java/ai/caramel/support/chat/ConversationRegistryCommitTest.java (expected to FAIL to compile until T057). Verify: `cd backend && mvn -q -B test -Dtest=ConversationRegistryCommitTest`
  - Details: API `boolean commitTurn(String conversationId, Runnable write)`. Tests:
    1. `runsTheWriteWhileTheTurnIsInFlight`: after `tryBeginTurn`, the write runs and the result is `true`.
    2. `skipsTheWriteAfterRemove`: `tryBeginTurn`, `remove`, then `commitTurn` does not run the write
       and returns `false`.
    3. `skipsTheWriteForAnUnknownConversation`.
    4. `removeWaitsForARunningCommit`: the write blocks on a `CountDownLatch`; a second thread calls
       `remove`; assert that thread is still alive after 200 ms; release the latch; join within 2 s.
- [X] T057 [US4] Add `commitTurn` and make `remove` take the same lock in backend/src/main/java/ai/caramel/support/chat/ConversationRegistry.java. Verify: `cd backend && mvn -q -B test -Dtest='ConversationRegistryCommitTest,ConversationExpiryTest'`
  - Details (research R-6):
    ```java
    public boolean commitTurn(String conversationId, Runnable write) {
        Entry entry = entries.get(conversationId);
        if (entry == null) return false;
        synchronized (entry) {
            if (entries.get(conversationId) != entry || !entry.inFlight.get()) return false;
            write.run();
            return true;
        }
    }
    public void remove(String conversationId) {
        Entry entry = entries.get(conversationId);
        if (entry == null) return;
        synchronized (entry) { entries.remove(conversationId, entry); }
        if (entry.turn != null) entry.turn.dispose();
    }
    ```
- [X] T058 [US4] Add the failure, cancel, timeout, and clear-race tests in backend/src/test/java/ai/caramel/support/chat/ChatServiceThinkingTest.java (expected: `clearDuringCommitLeavesMemoryEmpty` FAILS until T059; the others are regression guards that may already pass). Verify: `cd backend && mvn -q -B test -Dtest=ChatServiceThinkingTest`
  - Details:
    1. `failureAfterThinkingLeavesMemoryUnchanged`: turn 1 `answer("a1")`; turn 2
       `Flux.concat(Flux.just(thought("t")), Flux.error(new IOException("dropped")))` gives
       `Thinking`, `Failed(PROVIDER_UNAVAILABLE)`; memory is exactly `["q1", "a1"]` (FR-029).
    2. `cancelAfterThinkingLeavesMemoryUnchanged`: model is a `Sinks.many().unicast()` flux; emit
       `thought("t")` and `answer("a")`, then `thenCancel()`; memory is empty.
    3. `firstThinkingSatisfiesTheFirstOutputLimit`: virtual time; model
       `thenAnswer(inv -> Flux.concat(Flux.just(thought("t")), Mono.delay(Duration.ofSeconds(40)).map(i -> answer("a"))))`;
       `thenAwait(Duration.ofSeconds(41))` gives `Thinking`, `Token("a")`, `Done` (FR-027).
    4. `clearDuringCommitLeavesMemoryEmpty`: build the service with a `ChatMemory` wrapper whose
       `add(id, messages)` starts a thread that calls `service.clear(id)`, sleeps 100 ms, then
       delegates to the real memory and counts down a latch. Run `service.stream(id, "q").subscribe()`
       with model `answer("a")`, await the latch and join the clear thread (5 s timeouts). Memory is
       empty (R-6, FR-026). Delegate `get` and `clear` to the real memory.
- [X] T059 [US4] Route the memory write through `conversations.commitTurn` in backend/src/main/java/ai/caramel/support/chat/ChatService.java. Verify: `cd backend && mvn -q -B test -Dtest='ChatServiceThinkingTest,ChatServiceFailureTest,ChatServiceStreamTest'`
  - Details: inside the `Mono.fromRunnable` from T030:
    `conversations.commitTurn(conversationId, () -> chatMemory.add(conversationId, List.of(...)))`.
    Keep the blank-answer check outside the guard.
- [X] T060 [P] [US4] Add `thinkingThenProviderFailureIsAnInStreamErrorNot503` (regression guard, expected to PASS since T012) in backend/src/test/java/ai/caramel/support/web/ChatControllerStreamTest.java. Verify: `cd backend && mvn -q -B test -Dtest=ChatControllerStreamTest`
  - Details: stub `Flux.just(new ChatEvent.Thinking("t"), new ChatEvent.Failed(ChatFailure.of(ChatErrorCode.PROVIDER_UNAVAILABLE)))`;
    status is 200, body contains `event:thinking` and then `event:error` with `PROVIDER_UNAVAILABLE`
    (contract "Timing").
- [X] T061 [P] [US4] Add failure, done, retry, and reset cases in frontend/tests/hooks/useChat.thinking.test.tsx (expected to FAIL until T062). Verify: `cd frontend && npx vitest run tests/hooks/useChat.thinking.test.tsx`
  - Details (research R-13, data-model transitions):
    1. Error event while thinking (no token): `thinkingStatus === 'stopped'`, status `failed`
       (thinking does not count as content), error set.
    2. Stream ends with no terminal event while thinking: `thinkingStatus === 'stopped'`.
    3. Error after a token: `thinkingStatus === 'done'` (keeps its label), status `interrupted`.
    4. `done` with only thinking: status `interrupted`, no `error`, `thinkingStatus === 'done'`,
       `thinkingEndedAt` set at the `done` time (R-10).
    5. Retry after a failure: during the retry's first event, `content === ''` and `thinking`,
       `thinkingStatus`, `thinkingStartedAt`, `thinkingEndedAt` are all `undefined`; the user message
       is not duplicated (FR-025).
    6. `reset()` while thinking streams: `messages` is empty afterwards (FR-026).
- [X] T062 [US4] Implement the thinking failure, done, and retry transitions in frontend/src/hooks/useChat.ts. Verify: `cd frontend && npx vitest run tests/hooks`
  - Details: in `fail`, also set `thinkingStatus: m.thinkingStatus === 'streaming' ? 'stopped' : m.thinkingStatus`
    (keep `m.content !== ''` as the failed/interrupted rule). On `done`: if `m.thinkingStatus === 'streaming'`
    set `'done'` with `thinkingEndedAt: Date.now()`; set
    `status: m.content.trim() === '' ? 'interrupted' : 'complete'`. In `retry`, the patch also sets
    `thinking`, `thinkingStatus`, `thinkingStartedAt`, `thinkingEndedAt` to `undefined`. If an
    existing 001 test expects `complete` for an empty reply, change that one assertion to
    `interrupted` (research R-10 deliberate change) and add a comment citing R-10.
- [X] T063 [P] [US4] Add failure-placement tests (regression guard, expected to PASS since T040) in frontend/tests/components/MessageBubble.test.tsx. Verify: `cd frontend && npx vitest run tests/components/MessageBubble.test.tsx`
  - Details: assistant `status: 'failed'`, content `''`, `thinking: 't'`, `thinkingStatus: 'stopped'`,
    `error: { code: 'TIMEOUT', message: 'The reply took too long. Please try again.' }`, `onRetry` mock:
    the error text is inside the `article` but not inside `.thinking`; the Retry button is not inside
    `.thinking`; clicking Retry calls `onRetry` with the message id; the thinking label reads "Stopped".
    If it fails, fix only the `hideAnswerBody` condition in `frontend/src/components/MessageBubble.tsx`
    so it is true only while `status === 'streaming'`.

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: documentation, live checks, the quickstart run-through, and the full suites.

- [X] T064 [P] Update the architecture notes and commands in CLAUDE.md. Verify: `grep -n "support.reply.thinking.enabled\|support.reply.thinking.mode\|ThinkingSmokeIT\|event" CLAUDE.md`
  - Details (contract "Required edits", last row): under "Planned architecture" mention the
    `thinking` SSE event; the separate, collapsible thinking bubble above the answer; that thinking is
    never stored in chat memory (the service writes memory after a completed reply; there is no
    `MessageChatMemoryAdvisor`); and the `support.reply.thinking.enabled` (default `true`) and
    `support.reply.thinking.mode` (`native`/`tags`) properties. Update the `POST /api/chat` line to
    say the reply streams `thinking` and `token` events. Add the command
    "Live thinking spike (needs a key): `mvn -B test -Dtest=ThinkingSmokeIT`" to the backend list.
    Mention that assistant answers render as safe Markdown (`react-markdown` + `remark-gfm`, no raw HTML).
- [X] T065 [P] Record thinking next to each reply in the eval report in backend/src/test/java/ai/caramel/support/live/GuardrailEvalIT.java. Verify: `cd backend && mvn -q -B test-compile`
  - Details (R-14, FR-006): in `collect`, also gather `ChatEvent.Thinking` text into a separate
    builder and write it into the report lines as `thinking: ...` next to each reply. Pass checks
    stay on the answer text only.
- [X] T066 Run quickstart steps 1 and 2 (contract grep and all automated tests) from specs/003-thinking-answer-bubbles/quickstart.md. Verify: `grep -n "thinking" specs/001-tech-support-chat/contracts/sse-events.md 001-prd.md CLAUDE.md && cd backend && mvn -q -B test && cd ../frontend && npm test`
- [X] T067 Run quickstart step 3 (the live spike still holds) and note the result in specs/003-thinking-answer-bubbles/research.md. Verify: `cd backend && mvn -B test -Dtest=ThinkingSmokeIT && cat target/eval-report/thinking-spike.txt`
  - Details: a 503 line is provider overload; re-run up to 3 times. If thought parts stop arriving
    with no error, follow the fallback in quickstart step 3 and record it.
- [X] T068 Run quickstart step 4 (wire format with `curl`) and record the frame counts in specs/003-thinking-answer-bubbles/research.md. Verify: `grep -c "^event: \?thinking$" backend/target/quickstart-step4.txt && test "$(grep -c "^event: \?done$" backend/target/quickstart-step4.txt)" = "1"`
  - Details: start only the backend in the background (`cd backend && mvn -q spring-boot:run > target/run-step4.log 2>&1 &`,
    note its PID), wait until port 8082 answers, run the quickstart `curl` with
    `> backend/target/quickstart-step4.txt`. Expected: at least 1 `thinking` frame, exactly 1 `done`,
    no `thinking` after `done`. Stop only the process you started. If 8082 is busy for 10 minutes,
    record "skipped: port busy".
  - Note (Phase 7 run, left unchecked): the run passed on behaviour (34 thinking, 11 token, 1 done,
    nothing after done; research.md "Open items" 6), but this Verify exits 1 as written. The server
    writes `event:thinking` with no space (Spring encoder, as in 001), and the grep expects
    `event: thinking`. Fix the grep (`^event: \?thinking`) or the contract grammar, then re-run.
  - Note (Phase 7 second pass): Verify grep fixed to `^event: \?thinking$` plus an exactly-one `done`
    check. Re-run passed: 24 thinking, 24 token, 1 done (research.md "Open items" 6).
- [X] T069 Run quickstart step 5 (switch off) with the backend only and record the result in specs/003-thinking-answer-bubbles/research.md. Verify: `test "$(grep -c '^event: \?thinking$' backend/target/quickstart-step5.txt)" = "0" && test "$(grep -c '^event: \?token$' backend/target/quickstart-step5.txt)" -ge 1 && test "$(grep -c '^event: \?done$' backend/target/quickstart-step5.txt)" = "1"`
  - Details: start with `SUPPORT_REPLY_THINKING_ENABLED=false mvn -q spring-boot:run` from `backend/`,
    repeat the `curl` into `backend/target/quickstart-step5.txt`, then stop only that process.
  - Note (Phase 7 run, left unchecked): the run passed on behaviour (0 thinking, 10 token, 1 done;
    research.md "Open items" 7), but this Verify exits 1 as written, for the same no-space reason as
    T068. The `= "0"` half also always passes with the current grep, so it proves nothing yet.
  - Note (Phase 7 second pass): Verify grep fixed to the optional-space form and tightened (at least 1
    token, exactly 1 done). Re-run passed: 0 thinking, 25 token, 1 done (research.md "Open items" 7).
- [X] T070 Run quickstart steps 6 to 9 (thinking bubble, screen reader, Markdown and safety, failures) in a browser and record each result in specs/003-thinking-answer-bubbles/research.md under "Open items". Verify: `grep -n "Quickstart 6-9" specs/003-thinking-answer-bubbles/research.md`
  - Details: use `./run.sh`. If no browser or screen reader is available in this session, write
    "Quickstart 6-9: not run (no browser in this session); covered by ThinkingBubble, MessageBubble,
    MarkdownContent, and useChat.thinking tests" and move on. Stop only processes you started.
- [ ] T071 Run quickstart step 10 (live guardrail evals with thinking on) and review the report in backend/target/eval-report/. Verify: `cd backend && mvn -B test -Dtest=GuardrailEvalIT && ls target/eval-report/`
  - Details: check the off-topic and pricing prompts' thinking lines for invented pricing or account
    data (constitution workflow gate, FR-006). Record pass or concerns in research.md. Do not paste
    model text into research.md.
  - Note (Phase 7 run, left unchecked after 3 failed Verify runs): the off-topic and multi-turn
    thresholds failed in all three runs only because 27, 31 and 32 of 69 replies were provider 503s
    (`PROVIDER_UNAVAILABLE`). Every reply that completed passed, and the thinking review found no
    invented pricing or account data (research.md "Open items" 9). Re-run when the provider is quiet.
  - Note (Phase 7 second pass, still unchecked): run 4 failed the same two thresholds. 33 of 69 replies
    were 503s, every completed reply passed, and the thinking review passed (research.md "Open items" 9).
    Four failed runs in a row, all from provider overload. The stop rule applies. Re-run on a quiet provider.
- [X] T072 Run quickstart step 11 (production build, secret scan, backend package) for frontend/ and backend/. Verify: `cd frontend && npm run build && npm run verify:no-secrets && cd ../backend && mvn -q -B -DskipTests package`
- [X] T073 Run quickstart step 12 (first visible output latency on a warm server) and record the five timings in specs/003-thinking-answer-bubbles/research.md. Verify: `grep -n "SC-001" specs/003-thinking-answer-bubbles/research.md`
  - Details: without a browser, time five warm `curl` requests from send to the first `event:` line
    (for example `curl -N -s -w '%{time_starttransfer}\n' -o /dev/null ...`). Record the numbers and
    whether they meet about 2 s. Stop only processes you started.
- [X] T074 Run the full backend and frontend test suites and the frontend type-check one last time for backend/ and frontend/. Verify: `cd backend && mvn -q -B test && cd ../frontend && npx tsc --noEmit && npm test`

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1 Setup**: no dependencies. T004 needs T003 written first; T005 needs T004; T006 needs T005.
- **Phase 2 Foundational**: needs Phase 1. **T007 (spike) runs first** and decides whether
  T017–T021 and T025 run. T008–T010 (contract first, FR-030) come before T011+ code. Blocks all stories.
- **Phase 3 US1**: needs Phase 2. MVP.
- **Phase 4 US2**: needs US1 (T030 ChatService, T023 classifier, T040 MessageBubble).
- **Phase 5 US3**: needs Phase 2 only for `MarkdownContent` (T047–T052); T053–T054 need T040.
- **Phase 6 US4**: needs US1 (T030, T033, T040).
- **Phase 7 Polish**: needs all stories.

### Within-story order (tests first)

- Backend US1: T022 → T023, then T024–T029 (tests) → T030 → T031.
- Frontend US1: T032 → T033; T034 → T035 → T036 → T037; T039 → T040 (T040 also needs T035).
- US2: T041 → T042; T043 → T044; T045 → T046.
- US3: T047 → T048 → T049 → T050 → T051 → T052; T053 → T054.
- US4: T056 → T057 → T058 → T059; T061 → T062.

### Tasks that edit the same file (never parallel)

- `ChatService.java`: T030 → T044 → T059.
- `ChatServiceThinkingTest.java`: T024 → T025 → T043 → T058.
- `NativeThoughtClassifier*.java`: T022 → T023 → T041 → T042.
- `MessageBubble.tsx` / `MessageBubble.test.tsx`: T039 → T040 → T045 → T046 → T053 → T054 → T063.
- `MarkdownContent.tsx` / its test: T047 → T052 in order.
- `useChat.ts` / `useChat.thinking.test.tsx`: T032 → T033 → T061 → T062.
- `styles.css`: T038 → T055.
- `research.md`: T007, T067–T071, T073 in order.

## Parallel Examples

- **Phase 2**: T008, T009, T010 (three docs) together; T013 and T016 alongside T011–T012.
- **US1**: T026, T027, T028, T029 (four existing test files) together; T032, T034, T039 (three new
  frontend test files) together with the backend work; T038 (CSS) any time after T035.
- **US2**: T045 alongside T041–T044.
- **US3**: T047 and T055 together; the whole of US3 can run alongside US4's backend tasks (T056–T060).
- **US4**: T056, T060, T061, T063 together.
- **Polish**: T064 and T065 together.

## Implementation Strategy

### MVP first (User Story 1)

1. Phase 1, then Phase 2 (spike first, contract docs before code).
2. Phase 3 (US1). Stop and validate: the backend sends `thinking` frames, the thinking bubble
   streams, collapses, and toggles, and memory holds only question and answer. This already fixes
   the 001 leak of Gemma thoughts into answers (research R-1 finding 3).

### Incremental delivery

1. US2 adds the operator switch and the blank-thinking rule (also P1; ship with US1 if possible).
2. US3 adds safe Markdown answers.
3. US4 hardens failures, the New chat race, and Retry.
4. Polish updates `CLAUDE.md` and runs the live and manual checks.

## Notes

- `[P]` means different files and no dependency on an unfinished task.
- A Verify that is expected to FAIL must fail for the expected reason (missing class or a red
  assertion), not for an unrelated error. Fix unrelated errors before moving on.
- Never weaken an existing 001 test (SC-003). The only allowed assertion change is the R-10 empty
  reply case in T062.
