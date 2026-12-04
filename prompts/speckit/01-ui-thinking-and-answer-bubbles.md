# 01: Thinking in its own bubble, the answer in another

| | |
|---|---|
| Feature folder | `specs/003-thinking-answer-bubbles` |
| Git branch | `git checkout -b 003-thinking-answer-bubbles` |
| Depends on | the current `main` (feature 001 is implemented) |
| Model | Haiku 5.5 for every step |
| Skills Haiku should load | `spring-ai` (backend), `frontend-design` and `vercel-react-best-practices` (UI) |

**What changes.** Today the reply streams as a single `token` stream into a single bubble. After this feature, the model's reasoning streams as `thinking` events into a collapsible "Thinking" bubble, the answer streams as `token` events into the answer bubble, and the answer is rendered as safe Markdown.

**Two library facts that shape this feature.** Both were verified in the Spring AI 2.0.1 jars.

1. The Google GenAI module turns each response *part* into its own `Generation`. A thought part has `isThought = true` in its `AssistantMessage` metadata.
2. `ChatClient...stream().content()` and the streaming chat-memory aggregator read only `getResult()`, the first generation. Reasoning would leak into the answer and into memory. The service must therefore use `.stream().chatResponse()`, iterate `getResults()`, and write memory itself.

---

## Step 1: Constitution

Run `/clear`, then paste:

````text
/speckit-constitution Amend the existing constitution at .specify/memory/constitution.md for feature 003 "thinking and answer bubbles". This is a MINOR version bump (new guidance, no principle removed). Keep every existing principle and rule. Make only these changes:

1. Principle IV (Resilient, Streamed Provider Calls): add these rules.
   - The backend MAY request the model's reasoning ("thinking"). Thinking MUST be streamed as its own SSE event type named `thinking`, and MUST NEVER be mixed into `token` (answer) events.
   - The UI MUST render thinking in a separate bubble above the answer bubble. It is visually distinct, collapsible with an accessible toggle, and not announced by screen readers while it streams.
   - Thinking MUST NOT be written to chat memory and MUST NOT be sent back to the model on later turns. Only the user's message and the final answer text are remembered.
   - Thinking is controlled by configuration (`support.reply.thinking.enabled`, default true). With it off, the chat behaves exactly as before.
   - The first-token latency target (about 2 seconds) applies to the first visible output, whether it is thinking or answer.
2. Principle III (Grounded Support Persona): add that thinking is shown to customers, so the same guardrails apply to it. The system prompt MUST NOT contain anything that would be unsafe to show.
3. Principle V (Layered, Configuration-Driven Design): note that the SSE contract now includes the `thinking` event. 001-prd.md section 8 and specs/001-tech-support-chat/contracts/sse-events.md MUST be updated before implementation, as the existing contract rule requires.

Update the Sync Impact Report at the top of the file (old version, new version, the bump rationale, modified principles, and follow-ups: 001-prd.md section 8, sse-events.md, CLAUDE.md architecture notes). Set Last Amended to today's date. Do not edit any other file in this command. List the follow-ups instead.
````

**Check:** `head -40 .specify/memory/constitution.md` shows the new Sync Impact Report and the bumped version.

---

## Step 2: Specify

Run `/clear`, then paste:

````text
/speckit-specify SPECIFY_FEATURE_DIRECTORY=specs/003-thinking-answer-bubbles

Feature: show the assistant's thinking in its own bubble and the final answer in a separate bubble, in the Caramel AI tech-support chat (React + TypeScript frontend in frontend/, Spring Boot + Spring AI backend in backend/). Read 001-prd.md, the constitution, and specs/001-tech-support-chat/spec.md first. This feature extends feature 001. Keep every 001 requirement that this feature does not change.

User stories:

US1 (P1) - See the thinking separately from the answer. When a customer sends a question, a "Thinking" bubble appears under their message and fills with the model's reasoning as it streams. When the first answer text arrives, the thinking bubble stops, shows "Thought for N seconds", and collapses. The answer then streams into its own answer bubble below it. The customer can expand and collapse the thinking bubble with a button that has a correct aria-expanded state and works with the keyboard. While it streams, the thinking text is not announced by screen readers. The answer bubble is announced as it is today.

US2 (P1) - No thinking available. If thinking is disabled in configuration, or the model returns no thinking for a reply, no thinking bubble is shown and the chat behaves exactly as it does today.

US3 (P2) - Readable answers. The answer bubble renders Markdown safely: paragraphs, headings, ordered and unordered lists, tables, inline code, and fenced code blocks with a "Copy" button. Links open in a new tab with rel="noopener noreferrer". Raw HTML in model output is never rendered as HTML (no script execution and no injected elements). Thinking is shown as plain text, not Markdown.

US4 (P2) - Failures and actions keep working. If the reply fails or is interrupted while thinking or answering, the existing error banner and Retry appear on the answer bubble, and the thinking bubble is marked "Stopped". Retry clears both bubbles and starts again. "New chat" during thinking stops everything and clears the screen, as today. Rate-limit, busy, timeout and provider errors keep their existing messages.

Edge cases to specify:
- Thinking that arrives after the answer started is added to the thinking bubble without reopening it.
- Very long thinking has a maximum display height and scrolls inside the bubble.
- An empty thinking stream shows no bubble.
- Multi-turn follow-ups still work: the assistant remembers previous answers but not previous thinking.
- An older client that does not know the `thinking` event must still show the answer, because unknown SSE events are ignored.

Functional requirement themes: a separate `thinking` SSE event (data is a JSON string, like `token`); thinking is never stored in conversation memory; a configuration switch; accessible toggle; safe Markdown; the existing error, retry, new-chat and rate-limit behavior is unchanged.

Success criteria (measurable): first visible output (thinking or answer) within about 2 seconds in normal conditions; in automated tests, 0 characters of thinking appear in the answer bubble or in stored memory; all existing 001 tests still pass; an XSS test with "<img src=x onerror=alert(1)>" and "<script>" in model output renders them as text.

Out of scope: saving thinking or conversations to a database (feature 004 does that), showing thinking for reloaded chats, letting the user choose the thinking budget.
````

**Check:** read `specs/003-thinking-answer-bubbles/spec.md`. It should have 4 user stories with acceptance scenarios, and no `[NEEDS CLARIFICATION]` left. If questions were asked, answer them.

---

## Step 3: Plan

Run `/clear`, then paste:

````text
/speckit-plan Feature folder: specs/003-thinking-answer-bubbles. Read spec.md, the constitution, CLAUDE.md, specs/001-tech-support-chat/plan.md, research.md and contracts/, and the current code in backend/src/main/java/ai/caramel/support and frontend/src before planning. Use the spring-ai skill for every Spring AI decision. Produce plan.md, research.md, data-model.md, contracts/ and quickstart.md.

Technical direction (verified against the Spring AI 2.0.1 jars in ~/.m2; do not contradict these):

Backend
1. Thinking source. Spring AI 2.0.1 GoogleGenAiChatModel turns every response Part into its own Generation, and sets AssistantMessage metadata "isThought" (Boolean) from Part.thought(). Thinking is requested with the property spring.ai.google.genai.chat.include-thoughts=true (also available per request through GoogleGenAiChatOptions.builder().includeThoughts(true)). Do NOT set thinking-level: GoogleGenAiChatModel validates thinkingLevel per model and rejects unsupported models. thinking-budget is optional and only if the spike shows that Gemma accepts it.
2. Streaming API. ChatService MUST switch from chatClient.prompt()...stream().content() to .stream().chatResponse(). For each ChatResponse it iterates getResults(), not getResult(). For each Generation it reads getOutput().getText(), and isThought from getOutput().getMetadata(). It emits ChatEvent.Thinking(text) for thoughts and ChatEvent.Token(text) for answer text, and skips empty text. Reason: .content() and Spring AI's MessageAggregator read only getResult() (the first generation), so thoughts would leak into the answer and answer parts could be lost.
3. Memory. Remove MessageChatMemoryAdvisor from ChatClientConfig, because its streaming aggregation has the same getResult() problem. In ChatService: read the history with chatMemory.get(conversationId) before the call, pass it with .messages(history), then .user(message). Only after the stream completes normally, append the user message and one assistant message containing the concatenated answer text (no thinking), with chatMemory.add(conversationId, List.of(userMsg, assistantMsg)). A failed or cancelled turn writes nothing, so the old restoreMemory logic becomes unnecessary. Keep the busy and cancel semantics of ConversationRegistry. Build messages with UserMessage and AssistantMessage. AssistantMessage.builder().content(..).build() exists in 2.0.1. Verify constructor and builder signatures with the skill's verify script before coding.
4. ChatEvent gets a new record Thinking(String text). ChatController.toSse maps it to SSE event name "thinking", with data as a JSON string (same encoding as token). The pre-stream failure logic (switchOnFirst) still treats only a first Failed event as pre-stream.
5. Timeouts. The existing first-token timeout must fire only if NEITHER thinking nor answer arrives in time. It already applies to the first element of the Flux, so keep it on the merged event stream. Thinking consumes output tokens: measure whether max-output-tokens=1024 truncates answers when thinking is on, and record the chosen value in research.md (start with 2048).
6. Configuration. Add SupportProperties.Reply.Thinking(enabled boolean default true). When enabled=false, the request must set includeThoughts(false) per request through .options(GoogleGenAiChatOptions.builder().includeThoughts(false)). In Spring AI 2.0, ChatClientRequestSpec.options(...) takes a ChatOptions.Builder, not a built ChatOptions. Thought parts are also dropped server-side when disabled.
7. RESEARCH SPIKE R-1 (do first, gates the design). Write backend/src/test/java/ai/caramel/support/live/ThinkingSmokeIT.java, skipped without GOOGLE_API_KEY like ProviderSmokeIT. It streams one real question with include-thoughts=true and records how many thought vs answer parts arrived, plus any 4xx. Decision rule:
   (a) thought parts arrive: use native thoughts (items 1-6).
   (b) the model rejects include-thoughts or returns no thought parts: FALLBACK. Add to backend/src/main/resources/prompts/support-system.st an instruction to first write brief reasoning inside <thinking>...</thinking> and then the answer, and add a streaming ThinkingTagSplitter in the chat package. It is a small state machine that routes text inside the tags to Thinking events and the rest to Token events, and correctly handles a tag split across chunks (for example "<thi" + "nking>"). Unit-test it with every split position.
   The design must support both paths behind one interface (ReplyPartClassifier), chosen by property support.reply.thinking.mode=native|tags. Record the spike result in research.md.

Frontend
8. types/chat.ts: add {type:'thinking'; text:string} to ChatEvent. Add to ChatMessage: thinking?: string, thinkingStatus?: 'streaming'|'done'|'stopped', thinkingStartedAt?: number, thinkingEndedAt?: number.
9. api/sseParser.ts: decode the 'thinking' event exactly like 'token' (JSON string). Unknown events stay ignored.
10. hooks/useChat.ts: thinking events append to message.thinking. The first token event ends thinking (thinkingStatus 'done', thinkingEndedAt). Failure or abort sets thinkingStatus 'stopped'. Retry clears thinking and content.
11. New components/ThinkingBubble.tsx: a button toggle with aria-expanded and aria-controls. Expanded while streaming, auto-collapsed when the answer starts. Label "Thinking..." / "Thought for N seconds" / "Stopped". max-height with overflow:auto. The region has aria-live="off". MessageBubble renders ThinkingBubble above the assistant answer only when thinking is non-empty.
12. New components/MarkdownContent.tsx, using react-markdown and remark-gfm (new dependencies, pinned with ^ to the current major). Do not add rehype-raw: react-markdown does not render raw HTML without it, which keeps output XSS-safe. Custom renderers: links get target="_blank" rel="noopener noreferrer"; code blocks get a Copy button (navigator.clipboard.writeText). While streaming, render Markdown on every update (no extra parsing library). Assistant answers use MarkdownContent. User messages stay plain text.
13. Keep the bundle secret-free: npm run build && npm run verify:no-secrets must pass.

Contracts and docs to update in this feature: specs/001-tech-support-chat/contracts/sse-events.md (add the thinking event to the grammar: stream = *(thinking / token) (done / error)), 001-prd.md section 8, CLAUDE.md architecture notes. Create specs/003-thinking-answer-bubbles/contracts/sse-thinking-event.md describing the delta.

Test strategy (list concrete test classes in plan.md):
- Backend unit: ChatServiceThinkingTest. A mocked ChatModel returns Flux<ChatResponse> whose responses contain a thought Generation (metadata isThought=true) and an answer Generation in the SAME response, and in separate responses. Assert the event order and types, that memory after done contains exactly [UserMessage, AssistantMessage(answer only)], and that a failed turn leaves memory unchanged. Update existing ChatServiceStreamTest, MemoryWindowTest, ChatServiceFailureTest and ConversationIsolationTest to the new memory approach.
- Backend web: ChatControllerStreamTest gains a case asserting "event: thinking" frames with JSON-string data.
- ThinkingTagSplitterTest (fallback path), if built.
- Frontend: sseParser.test.ts (thinking event), useChat.thinking.test.tsx (append, end on first token, stopped on failure, retry clears), ThinkingBubble.test.tsx (aria-expanded toggling, collapsed after answer starts), MarkdownContent.test.tsx (renders list and code, Copy button, XSS strings render as text).
- quickstart.md: manual check steps with the dev servers (./run.sh), including toggling support.reply.thinking.enabled=false.

Constitution check: fill the gate table for Principles I-VI against this plan. Expected: all PASS, with the contract update listed as required work.
````

**Check:** `plan.md` has the spike R-1 with a decision rule, `research.md` exists, and `contracts/sse-thinking-event.md` exists.

---

## Step 4: Tasks

Run `/clear`, then paste:

````text
/speckit-tasks Feature folder: specs/003-thinking-answer-bubbles. Generate tasks.md from plan.md, spec.md, research.md, data-model.md and contracts/.

Rules for the task list (a small model will execute it, so be explicit):
1. Phases: Phase 1 Setup (branch check, dependencies react-markdown and remark-gfm, config property). Phase 2 Foundational (research spike R-1 FIRST, then ChatEvent.Thinking, the SSE contract doc and PRD update, the sseParser change). Then one phase per user story in priority order (US1, US2, US3, US4). The last phase is Polish (CLAUDE.md, quickstart run-through, full test suites).
2. Every task uses the format "- [ ] T### [P?] [US#?] <imperative description> in <exact file path>" and ends with "Verify: <exact command>", for example "Verify: cd backend && mvn -q -B test -Dtest=ChatServiceThinkingTest" or "Verify: cd frontend && npx vitest run tests/components/ThinkingBubble.test.tsx".
3. Tests first: for each behavior, the test-writing task comes before the implementation task, and its Verify step is expected to FAIL until the implementation task.
4. Keep tasks small: one file or one behavior per task, about 30 minutes or less. Split anything bigger.
5. Mark [P] only when tasks touch different files and have no dependency.
6. Include explicit tasks to update the existing tests that change because of the memory refactor (ChatServiceStreamTest, MemoryWindowTest, ChatServiceFailureTest, ConversationIsolationTest).
7. The spike task must state both outcomes and say: "Record the result in research.md, set support.reply.thinking.mode, and skip the T### tag-splitter tasks if mode=native." Put the tag-splitter tasks in Phase 2, marked "(only if mode=tags)".
8. Add one checkpoint line at the end of each phase: "Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test".
9. Add this note at the top of tasks.md, verbatim: "Mark each task [X] immediately after its Verify command passes. Never mark a task without running its Verify command."
````

**Check:** every task has a file path and a `Verify:` command, and the spike is the first task in Phase 2.

*Optional, still Haiku:* `/clear`, then `/speckit-analyze` to catch gaps between spec, plan and tasks before you build.

---

## Step 5: Implement (one phase per session)

Run `/clear`, replace `<N>` with the phase number, and paste. Repeat for every phase in `tasks.md`.

````text
/speckit-implement Feature folder: specs/003-thinking-answer-bubbles. Execute ONLY Phase <N> of tasks.md, then stop.

Ground rules:
1. Before coding, read tasks.md, plan.md, research.md, contracts/, the constitution and CLAUDE.md. Load the spring-ai skill for backend tasks. Load the frontend-design and vercel-react-best-practices skills for UI tasks.
2. Do the tasks of Phase <N> in order. [P] tasks may be done in any order within the phase.
3. For each task: write or adjust the test first, run its Verify command and confirm it fails for the right reason, implement, then run Verify again. As soon as it passes, edit tasks.md and change that task's "- [ ]" to "- [X]", before starting the next task. Never mark a task done without a passing Verify. For documentation-only tasks, verify by re-reading the changed section.
4. Don't guess Spring AI APIs. If a symbol does not compile, run: bash .claude/skills/spring-ai/scripts/verify-spring-ai.sh class <fully.qualified.ClassName> (or "props <prefix>" for property keys), and adapt to what the jar really has.
5. Stay in scope: change only the files named by the current task, plus the tests it requires. Do not refactor unrelated code. Do not change the persona or guardrails in backend/src/main/resources/prompts/support-system.st, except where a task says so (thinking fallback only).
6. Stop rule: if the same Verify fails 3 times in a row, stop. Leave the task unchecked and report the command, the error output, and two hypotheses. Never delete, skip, @Disabled, or weaken a test to make it pass.
7. Never print, log, or commit GOOGLE_API_KEY or the contents of .env.
8. At the end of the phase, run the checkpoint: cd backend && mvn -q -B test, then cd frontend && npm test && npm run build && npm run verify:no-secrets. Fix regressions caused by this phase before reporting.
9. Final report: task IDs completed, test counts (passed/failed/skipped), anything deferred and why, and the next phase number.
````

After the last phase, run one more `/clear` and paste:

````text
/speckit-implement Feature folder: specs/003-thinking-answer-bubbles. Do not start new tasks. Verify the feature is complete: (1) every task in tasks.md is [X]; list any that are not. (2) Run all backend and frontend checks from CLAUDE.md and report the counts. (3) Walk through quickstart.md and report each step as pass or fail. (4) Confirm that sse-events.md, 001-prd.md section 8 and CLAUDE.md describe the thinking event. Fix only documentation gaps. For code gaps, report them and leave them alone.
````

---

## Done when

- [ ] In the running app (`./run.sh`), a question shows a Thinking bubble that streams, collapses to "Thought for N seconds" when the answer starts, and expands again on click or with the keyboard.
- [ ] With `support.reply.thinking.enabled=false`, no thinking bubble appears and the chat works as before.
- [ ] Answers render lists, tables and code blocks. The Copy button works. `<script>` in model output shows as text.
- [ ] A follow-up question works, and the backend test proves that memory holds only user messages and answers.
- [ ] Error, Retry, New chat and rate limiting still behave as in feature 001.
- [ ] All backend and frontend tests pass, and `verify:no-secrets` passes.
- [ ] `research.md` records the outcome of spike R-1 (native thoughts or the tag fallback).
