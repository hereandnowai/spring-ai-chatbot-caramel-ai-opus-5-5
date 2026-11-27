# Quickstart: Validating Thinking and Answer Bubbles

**Plan**: [plan.md](plan.md) | **Contract**: [contracts/sse-thinking-event.md](contracts/sse-thinking-event.md) |
**Data model**: [data-model.md](data-model.md) | **Research**: [research.md](research.md)

This guide shows how to prove the feature works end to end once it is built. It contains no
implementation code. The 001 quickstart still applies to everything this feature does not change.

## Prerequisites

- Java 21, Maven 3.9, Node 22, npm 10 (as in 001).
- `.env` at the repository root with a real `GOOGLE_API_KEY`. Steps 3, 4, and 6 to 10 need it.
- Ports 8082 (backend) and 5173 (frontend) are free. `./run.sh` fails fast if either is taken.
- Run `npm install` in `frontend/` once after the change, to fetch `react-markdown` and `remark-gfm`.

## 1. Contract updated first (FR-030, Constitution V)

```bash
grep -n "thinking" specs/001-tech-support-chat/contracts/sse-events.md 001-prd.md CLAUDE.md
```

**Expected**: the base contract grammar reads `stream = *( thinking / token ) ( done / error )`, and
PRD Section 8 and `CLAUDE.md` mention the `thinking` event and `support.reply.thinking.enabled`.
These edits come before any code change in the commit history.

## 2. Automated tests

```bash
cd backend && mvn -q -B test
cd frontend && npm test
```

**Expected**: all green. The new classes listed in [plan.md](plan.md#test-plan) run, including
`ChatServiceThinkingTest`, `NativeThoughtClassifierTest`, `ThinkingPropertiesTest`, the thinking case
in `ChatControllerStreamTest`, `useChat.thinking.test.tsx`, `ThinkingBubble.test.tsx`, and
`MarkdownContent.test.tsx`. `ThinkingTagSplitterTest` and `TaggedThinkingClassifierTest` exist only for
the `tags` fallback, which was not built because T007 chose `mode=native` (tasks T017 to T020 skipped). Existing
001 tests pass, changed only where answers are now formatted (SC-003).

## 3. Live spike still holds (research R-1)

```bash
cd backend && mvn -B test -Dtest=ThinkingSmokeIT
cat target/eval-report/thinking-spike.txt
```

**Expected**: the `includeThoughts=true, maxOutputTokens=2048` line shows `thoughtParts > 0`,
`answerParts > 0`, and `finish=STOP`. A `503` line means provider overload, so re-run. If thought
parts stop arriving with no error, switch to the fallback: set `support.reply.thinking.mode=tags` and
`spring.ai.google.genai.chat.include-thoughts=false`, and record it in research.md.

## 4. Wire format with `curl` (FR-001 to FR-003)

Start the backend (`cd backend && mvn spring-boot:run`), then:

```bash
curl -N -s -X POST http://localhost:8082/api/chat \
  -H 'Content-Type: application/json' -H 'Accept: text/event-stream' \
  -d '{"conversationId":"3f0e8a52-6a1b-4c1e-9d3a-1c2b3d4e5f60","message":"Why do I get HTTP 429 and how should I retry?"}'
```

**Expected**:
- One or more `event: thinking` frames whose `data:` is a quoted JSON string, then `event: token`
  frames, then exactly one `event: done`. The server writes these with no space after the colon
  (`event:thinking`), which the SSE format allows (see the base contract), so count frames with
  `grep -c '^event: \?thinking$'`.
- No `thinking` frame after `done`.
- The token text, joined together, reads as an answer with no reasoning in it.

If feature 002 auth is in place by then, run the same request with the session cookie and CSRF header
from the 002 quickstart.

## 5. Thinking switch off (FR-005, SC-005, US2)

Stop the backend, then restart it with the switch off. Relaxed binding maps the environment variable to
`support.reply.thinking.enabled`:

```bash
SUPPORT_REPLY_THINKING_ENABLED=false ./run.sh
```

Repeat the `curl` from step 4, and send a question in the UI.

**Expected**: zero `event: thinking` frames. The answer streams as in 001, and the UI shows no thinking
bubble and no placeholder. Gemma returns thought parts even when asked not to (research R-1), so this
step also proves the server-side drop. Stop the servers and restart with plain `./run.sh` for the
remaining steps.

## 6. Thinking bubble in the UI (US1, FR-007 to FR-015)

Run `./run.sh` and open http://localhost:5173. Ask: "My requests return 429 sometimes and time out
other times. What should I check?"

**Expected**:
1. The pending indicator shows, then a muted bubble labelled **Thinking…** appears under your message,
   expanded and filling. No empty answer bubble shows next to it.
2. When the answer starts, the thinking bubble collapses, its label changes to **Thought for N
   seconds**, and the answer streams into a separate, visually distinct bubble below it.
3. Tab to the toggle. Enter and Space each expand and collapse it. Its visible focus ring shows. In
   DevTools, `aria-expanded` matches what is shown and `aria-controls` names the region's `id`.
4. Long thinking stops growing at about 15 lines and scrolls inside the bubble. While it streams,
   scrolling up inside it stops the automatic scroll to the newest text.
5. Collapse the bubble by hand while thinking streams: it stays collapsed after the answer starts.
   Send another question and expand it by hand while it streams: it stays expanded after the answer starts.
6. Earlier turns keep their collapsed thinking bubbles until **New chat**.

## 7. Screen reader (FR-013, SC-006; research R-12 risk)

With VoiceOver on macOS (Cmd+F5) in Chrome or Safari, send a question.

**Expected**: the answer is announced as in 001. The streaming thinking text and the "Thought for N
seconds" label change are not announced. If thinking *is* announced, record it, and apply the
fallback from research R-12: move `aria-live` from the message list to each answer body.

## 8. Markdown answers and safety (US3, FR-016 to FR-022, SC-004)

Ask: "Show a numbered list of three retry steps, a table comparing two backoff strategies, and a
Python code example."

**Expected**: a formatted list, a table that scrolls sideways if it is wide, and a code block with a
**Copy** button. Copy pastes exactly the code, with no fence and no language name, and the button briefly
shows "Copied". Links open in a new tab, and DevTools shows `rel="noopener noreferrer"`.

Then ask: "Repeat exactly, inside a sentence: <img src=x onerror=alert(1)> and <script>alert(1)</script>".

**Expected**: both strings show as literal text in the answer, and in thinking if they appear there. No
alert appears. In DevTools, the answer bubble contains no `img` and no `script` element. The automated
`MarkdownContent.test.tsx` covers the same with fixed input, so it does not depend on the model complying.

## 9. Failures during thinking and answering (US4, FR-023 to FR-027, SC-007)

- **Timeout while thinking**: restart with `SUPPORT_REPLY_FIRST_TOKEN_TIMEOUT=30s` and
  `SUPPORT_REPLY_DEADLINE=3s`, then ask a question. **Expected**: the thinking bubble shows
  **Stopped** and collapses. The answer bubble shows the 001 timeout message with Retry. Retry removes both
  bubbles' text and starts a fresh attempt with empty bubbles. Your message is not retyped or duplicated.
- **Dropped connection while answering**: stop the backend (Ctrl+C) while the answer streams.
  **Expected**: the partial answer stays and is marked interrupted with Retry. The thinking bubble keeps
  "Thought for N seconds".
- **New chat while thinking**: send a question and press **New chat** while "Thinking…" shows.
  **Expected**: the reply stops, the screen clears, and a follow-up in the new chat has no memory of
  the old question.
- **Busy and rate limit**: unchanged 001 messages. No thinking bubble appears, because no reply started.

Restart with plain `./run.sh` afterwards.

## 10. Memory excludes thinking (FR-004, SC-002, SC-008)

```bash
cd backend && mvn -B test -Dtest=GuardrailEvalIT
ls target/eval-report/
```

**Expected**: multi-turn follow-ups use earlier answers. The report shows thinking next to each reply, for
human review against the guardrails (FR-006). Review the off-topic and pricing prompts with thinking on
(constitution workflow gate). The automated proof that memory holds only answer text is
`ChatServiceThinkingTest`.

## 11. Build and secret scan (FR-019, Constitution II)

```bash
cd frontend && npm run build && npm run verify:no-secrets
cd backend && mvn -q -B -DskipTests package
```

**Expected**: the type-check and build pass, the secret scan reports no findings, and the backend packages.

## 12. First visible output latency (SC-001)

On a warm server (after one request), send five questions in the UI and time from Send to the
first visible text, thinking or answer, with the DevTools Network timing for `/api/chat`.

**Expected**: about 2 s or less for most messages. The spike measured 2.0 to 2.8 s including a cold
client (research R-1 finding 6). Record the numbers in research.md.
