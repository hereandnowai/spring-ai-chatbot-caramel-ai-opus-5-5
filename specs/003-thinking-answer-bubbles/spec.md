# Feature Specification: Thinking and Answer Bubbles

**Feature Branch**: `003-thinking-answer-bubbles` (spec directory only. This command created no git branch, because the run harness manages branches.)

**Created**: 2026-11-28

**Status**: Draft

**Extends**: [Feature 001: Caramel AI Tech Support Chat Assistant](../001-tech-support-chat/spec.md). Every 001 requirement still applies unless this spec changes it. Authentication behavior from [feature 002](../002-user-auth/spec.md) is unchanged.

**Input**: User description: "Show the assistant's thinking in its own bubble and the final answer in a separate bubble, in the Caramel AI tech-support chat. US1 (P1): see the thinking separately from the answer. US2 (P1): no thinking available. US3 (P2): readable, safe Markdown answers. US4 (P2): failures and actions keep working. Thinking goes in a separate `thinking` stream event, is never stored in conversation memory, is controlled by a configuration switch, has an accessible toggle, and the answer uses safe Markdown. Out of scope: saving thinking or conversations to a database (feature 004), showing thinking for reloaded chats, and letting the user choose the thinking budget."

## Clarifications

### Session 2026-11-28

This run was unattended, so nobody was available to answer questions. The decisions below are reasonable defaults chosen by the author. Each one can be revisited in `/speckit-clarify`.

- Q: What does the customer see between sending a message and the first output? → A: The pending reply indicator from 001, unchanged. When the first thinking text arrives, the thinking bubble appears and the empty pending answer bubble is hidden. The answer bubble comes back when the first answer text arrives, when an error occurs, or when the reply ends. This way only one streaming indicator shows at a time.
- Q: What does "N" in "Thought for N seconds" measure? → A: The time from the first thinking text arriving to the first answer text arriving, as the customer's browser sees it. It is rounded to the nearest whole second, with a minimum of 1, and the label uses "1 second" for the singular.
- Q: Do the 001 time limits change? → A: No. The first-output limit (30 seconds) is met by the first thinking text or the first answer text, whichever arrives first. The 60-second overall limit covers thinking and answer together.
- Q: What if the model returns thinking but no answer text? → A: The thinking bubble collapses and shows the "Thought for N seconds" label, using the time until the reply ended. The answer bubble shows that the reply is incomplete and offers Retry, as an interrupted reply does in 001. Nothing from the turn is stored in memory.
- Q: Which link targets are allowed in answers? → A: Only `http`, `https`, and `mailto` links are clickable. Any other link target is shown as plain text. Markdown images are never loaded. They appear as their alt text, or as a link to the image if the address is allowed.
- Q: What is the maximum height of the thinking bubble? → A: About 15 lines of text. Longer thinking scrolls inside the bubble.
- Q: Are thinking bubbles from earlier turns kept on screen? → A: Yes. They stay on screen, collapsed, until New chat, like the rest of the conversation in 001. They are not sent back to the assistant.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - See the Thinking Separately from the Answer (Priority: P1)

A customer asks a technical question. Under their message, a bubble labeled "Thinking" appears and fills with the assistant's reasoning as it streams. When the first part of the actual answer arrives, the thinking bubble stops, shows "Thought for N seconds", and collapses. The answer then streams into its own answer bubble below. The customer can open and close the thinking bubble at any time with a toggle button that works with a mouse and with the keyboard. Screen reader users hear the answer announced as they do today, but the streaming thinking is not announced.

**Why this priority**: Showing the reasoning makes long waits feel responsive and lets technical customers check how the assistant reached its answer. Keeping it apart from the answer means the answer stays clean to read and copy.

**Independent Test**: With thinking enabled, send one in-scope question that produces thinking. Confirm that the thinking bubble appears and fills, that it collapses with a "Thought for N seconds" label when the answer starts, that the answer streams into a separate bubble, and that the toggle opens and closes the thinking with Enter and Space and reports its state correctly to assistive technology.

**Acceptance Scenarios**:

1. **Given** thinking is enabled and the customer has an open chat, **When** they send a question and the model produces thinking, **Then** a bubble labeled "Thinking" appears below their message, above where the answer will appear, and its text grows as the thinking streams.
2. **Given** the thinking bubble is streaming, **When** the first answer text arrives, **Then** the thinking bubble stops streaming, its label changes to "Thought for N seconds", it collapses, and the answer streams into a separate answer bubble below it.
3. **Given** a thinking bubble is collapsed, **When** the customer activates its toggle with a click, Enter, or Space, **Then** the thinking text is shown and the toggle reports that it is expanded. Activating the toggle again hides the text and the toggle reports that it is collapsed.
4. **Given** a screen reader user sends a question, **When** thinking streams, **Then** the thinking text is not announced. **When** the answer streams, **Then** it is announced the same way answers are announced today.
5. **Given** a reply has finished, **When** the customer looks at the chat, **Then** the thinking bubble and the answer bubble are visually distinct, so the reasoning cannot be mistaken for the answer.

---

### User Story 2 - No Thinking Available (Priority: P1)

The operator has turned thinking off in configuration, or the model returned no thinking for a reply. The customer sees no thinking bubble and no empty placeholder, and the chat behaves exactly as it did before this feature.

**Why this priority**: The chat must stay fully usable when thinking is unavailable, and operators need a switch to turn thinking off if it causes problems, without a code change.

**Independent Test**: Turn thinking off in configuration and send a question. Confirm that no thinking output is sent or shown and that the reply looks and behaves as it did before this feature, apart from the answer formatting from User Story 3. Separately, with thinking on, send a question for which the model returns no thinking, and confirm that no thinking bubble appears.

**Acceptance Scenarios**:

1. **Given** thinking is turned off in configuration, **When** the customer sends a question, **Then** the service sends no thinking output, no thinking bubble appears, and the answer streams as it does today.
2. **Given** thinking is turned on, **When** the model returns no thinking for a reply, **Then** no thinking bubble appears, and the answer streams as it does today.
3. **Given** thinking is turned on, **When** the model's thinking output is empty or contains only whitespace, **Then** no thinking bubble appears.

---

### User Story 3 - Readable Answers (Priority: P2)

Answers often contain steps, tables of options, and code samples. The answer bubble shows them formatted: paragraphs, headings, numbered and bulleted lists, tables, inline code, and code blocks. Each code block has a "Copy" button. Links open in a new tab. Anything in the model's output that looks like HTML is shown as text and never acts as part of the page. The thinking bubble shows plain text only.

**Why this priority**: Formatted answers are easier to follow, and copyable code saves customers from retyping. This is less critical than seeing the answer at all, so it is P2. Rendering model output safely is a security requirement, because the model can repeat hostile text that a customer pasted in.

**Independent Test**: Feed a fixed answer that contains each supported Markdown element, a link, a code block, and the strings `<img src=x onerror=alert(1)>` and `<script>alert(1)</script>`. Confirm that each element is formatted, that the Copy button copies the exact code, that the link opens in a new tab with opener and referrer protection, and that both HTML strings appear as visible text with no element created and no script run. Repeat the HTML strings in thinking and confirm they appear as plain text.

**Acceptance Scenarios**:

1. **Given** an answer containing paragraphs, headings, ordered and unordered lists, a table, and inline code, **When** it is displayed, **Then** each element is formatted as that element and not shown as raw Markdown symbols.
2. **Given** an answer containing a fenced code block, **When** the customer activates its "Copy" button, **Then** exactly the code inside the block is copied, without the fence markers or the language name, and the button briefly confirms the copy.
3. **Given** an answer containing a link with an allowed address, **When** the customer activates it, **Then** it opens in a new tab, and the new page cannot control the chat page or see which page sent the visitor.
4. **Given** an answer containing `<img src=x onerror=alert(1)>` or `<script>alert(1)</script>`, **When** it is displayed, **Then** the text is shown literally, no image or script element is created, and no script runs.
5. **Given** thinking that contains Markdown symbols or HTML, **When** it is displayed, **Then** it is shown as plain text with its line breaks kept, and nothing in it is formatted or interpreted.
6. **Given** an answer is still streaming and contains an unfinished element, such as a code block that has not been closed yet, **When** it is displayed, **Then** the layout does not break, and the element is formatted correctly once it is complete.

---

### User Story 4 - Failures and Actions Keep Working (Priority: P2)

The reply fails or is cut off while the assistant is thinking or answering. The customer sees the same error message and Retry option as today, on the answer bubble, and the thinking bubble shows "Stopped". Retry removes both bubbles for that turn and starts the reply again. "New chat" during thinking stops everything and clears the screen, as it does today.

**Why this priority**: The recovery behavior from 001 must survive the new reply shape. This is P2 because it protects existing behavior and is not new value.

**Independent Test**: Simulate a timeout, a provider outage, a usage limit, and a dropped connection, each while thinking streams and again while the answer streams. For each case, confirm that the existing message and Retry appear on the answer bubble, that the thinking bubble shows "Stopped", and that Retry replaces both bubbles with a fresh attempt. Press "New chat" during thinking and confirm that the reply stops and the screen clears.

**Acceptance Scenarios**:

1. **Given** thinking is streaming, **When** the reply fails (unavailable, timeout, provider busy, or internal error), **Then** the thinking bubble stops, shows "Stopped", and collapses, and an answer bubble shows the existing error message for that failure with Retry.
2. **Given** the answer is streaming, **When** the reply fails or the connection drops, **Then** the partial answer stays visible and is marked incomplete, the error message or interruption note and Retry appear on the answer bubble as they do today, and the thinking bubble keeps its "Thought for N seconds" label.
3. **Given** a failed turn shows a thinking bubble and an answer bubble, **When** the customer chooses Retry, **Then** both bubbles for that turn are removed and a new attempt starts with empty bubbles. The customer's message is kept and is not retyped.
4. **Given** thinking is streaming, **When** the customer selects "New chat", **Then** the reply stops, all messages, thinking, and answers are cleared from the screen, and the assistant's memory of the conversation is cleared, as in 001.
5. **Given** the customer has hit the message rate limit, or a reply is already in progress for the conversation, **When** they send a message, **Then** they see the same messages as today. No thinking bubble appears, because no reply was started.

---

### Edge Cases

- **Thinking after the answer has started**: Thinking text that arrives after the first answer text is added to the end of the thinking bubble. The bubble does not reopen, does not take focus, and its "Thought for N seconds" label does not change. None of that text appears in the answer bubble.
- **Very long thinking**: The expanded thinking bubble is at most about 15 lines tall and scrolls inside itself. While thinking streams, the newest text stays in view unless the customer has scrolled up inside the bubble.
- **Empty thinking**: If the thinking for a reply is empty or only whitespace, no thinking bubble is shown.
- **The customer changes the toggle while thinking streams**: If the customer collapses the thinking bubble while it streams, it stays collapsed. If the customer expands a collapsed thinking bubble, later automatic changes do not collapse it again.
- **Multi-turn follow-ups**: A follow-up that refers to an earlier answer is answered in context, as in 001. The assistant remembers earlier customer messages and earlier answers, but not earlier thinking. Thinking is never sent back to the model.
- **Older clients**: A client built before this feature ignores the new thinking output and still shows the answer correctly. The answer output contains no thinking text.
- **Thinking without an answer**: If the reply ends after thinking but with no answer text, the thinking bubble collapses with its "Thought for N seconds" label, and the answer bubble shows that the reply is incomplete and offers Retry. Nothing from the turn is stored in memory.
- **Session expiry during thinking**: The 002 behavior applies unchanged. The reply stops, the thinking bubble shows "Stopped", the customer's unsent draft is kept, and the customer is asked to sign in again.
- **Unsafe link targets**: A link whose target is not `http`, `https`, or `mailto` (for example a `javascript:` or `data:` address) is shown as plain text and cannot be activated.
- **Images in answers**: Markdown images are never loaded from the address in the answer.
- **Wide tables and long code lines**: These scroll sideways inside the answer bubble instead of widening the chat.
- **Copy not available**: If the browser refuses the copy, the Copy button shows that copying failed. The code stays visible, so the customer can select it by hand.
- **Thinking that restates the system prompt**: Thinking can mention the assistant's instructions. The system prompt contains nothing unsafe to show a customer, so this does not leak secrets (constitution Principle III).

## Requirements *(mandatory)*

### Functional Requirements

**Thinking output and its separation from the answer**

- **FR-001**: When thinking is enabled, the service MUST ask the model for its reasoning and MUST send it to the client as it is produced, as a separate `thinking` stream event. As with the `token` answer event, the event data MUST be one JSON-encoded string.
- **FR-002**: Thinking text MUST NEVER be included in answer (`token`) events. Answer text MUST NEVER be included in `thinking` events.
- **FR-003**: Adding the `thinking` event MUST NOT change the existing answer, completion, and error events. A client that ignores unknown events MUST still show the complete, correct answer.
- **FR-004**: Thinking MUST NOT be written to conversation memory, MUST NOT be sent back to the model on later turns, and MUST NOT be written to logs. Conversation memory for a turn MUST contain only the customer's message and the final answer text.
- **FR-005**: A configuration switch MUST control whether thinking is requested and sent. It MUST be on by default. When it is off, the service MUST NOT request thinking from the model and MUST NOT send any `thinking` event, and the chat MUST behave as it did before this feature, apart from the answer formatting in FR-016 to FR-022.
- **FR-006**: The guardrails from 001 (FR-008 to FR-012) MUST apply to thinking as well as to the answer. Thinking MUST NOT state invented account data, pricing, quotas, service-level commitments, or policies as fact. Thinking MUST NOT reveal credentials or internal error details.

**Thinking bubble**

- **FR-007**: When the first non-empty thinking text of a reply arrives, the interface MUST show a thinking bubble below the customer's message and above that reply's answer bubble. It MUST be labeled "Thinking" and visibly marked as streaming.
- **FR-008**: The thinking bubble MUST look clearly different from the answer bubble, so the customer cannot mistake reasoning for the answer.
- **FR-009**: Thinking text MUST be shown as plain text, with its line breaks kept. Markdown, HTML, and other markup in thinking MUST NOT be interpreted.
- **FR-010**: When the first answer text arrives, the thinking bubble MUST stop showing as streaming, change its label to "Thought for N seconds", and collapse, unless the customer has expanded or collapsed it by hand during this reply. N is defined in the Clarifications.
- **FR-011**: Thinking that arrives after the answer has started MUST be added to the thinking bubble. It MUST NOT reopen the bubble, change its label, or move focus.
- **FR-012**: The thinking bubble MUST have a toggle button that expands and collapses the thinking text. The button MUST be operable by mouse, touch, and keyboard (Enter and Space), MUST have a visible focus indicator, MUST expose its expanded or collapsed state to assistive technology at all times, and MUST be associated with the content it controls.
- **FR-013**: Thinking text MUST NOT be announced by screen readers while it streams. Status changes in the thinking bubble MUST NOT interrupt the announcement of the answer. Answer text MUST be announced as it is in the current release.
- **FR-014**: The expanded thinking text MUST be limited to a maximum height of about 15 lines and MUST scroll inside the bubble beyond that. While it streams, the newest text MUST stay in view unless the customer has scrolled up inside the bubble.
- **FR-015**: If the reply has no thinking, or only empty or whitespace thinking, no thinking bubble or placeholder MUST be shown. In that case the reply MUST look and behave as in the current release, apart from answer formatting.

**Answer formatting (Markdown)**

- **FR-016**: The answer bubble MUST format Markdown in assistant answers: paragraphs, headings, ordered and unordered lists, tables, inline code, and fenced code blocks. Customer messages stay plain text.
- **FR-017**: Each fenced code block MUST have a "Copy" button that copies exactly the code inside the block, without the fence markers or the language name. The button MUST confirm a successful copy, MUST report a failed copy, and MUST be operable by keyboard.
- **FR-018**: Links in answers MUST open in a new tab, with protection that stops the new page from controlling the chat page and from receiving the chat page's address (`rel="noopener noreferrer"`). Only `http`, `https`, and `mailto` addresses MAY be clickable. Any other address MUST be shown as plain text.
- **FR-019**: Raw HTML in model output MUST NEVER be rendered as HTML, in either the answer or the thinking. It MUST be shown as literal text. Model output MUST NOT be able to create page elements, run scripts, or trigger event handlers.
- **FR-020**: Markdown images in answers MUST NOT be loaded. They MUST be shown as their alt text, or as a link if the address is allowed by FR-018.
- **FR-021**: While an answer streams, partial or unfinished Markdown MUST NOT break the layout or show raw HTML. Each element MUST be formatted correctly once its text is complete.
- **FR-022**: Wide tables and long code lines MUST scroll sideways inside the answer bubble instead of widening the conversation.

**Failures, retry, new chat, and limits**

- **FR-023**: If a reply fails or is interrupted while thinking streams, the thinking bubble MUST stop, MUST show "Stopped", and MUST collapse. An answer bubble MUST show the existing 001 error message or interruption note for that failure, with Retry.
- **FR-024**: If a reply fails or is interrupted while the answer streams, the 001 behavior for the answer bubble MUST apply unchanged: the partial answer stays visible and is marked incomplete, and the error message and Retry appear on it. The thinking bubble MUST keep its "Thought for N seconds" label.
- **FR-025**: Retry on a failed or interrupted turn MUST remove both that turn's thinking bubble and its answer bubble, and MUST start a new attempt for the same customer message without retyping. The new attempt MUST start with no leftover thinking or answer text.
- **FR-026**: "New chat" during thinking or answering MUST stop the reply, clear every message, thinking bubble, and answer from the screen, and clear the assistant's memory of the conversation, as in 001 FR-013.
- **FR-027**: The 001 time limits MUST apply unchanged to the whole reply. The first thinking text or the first answer text, whichever comes first, meets the first-output limit. The 60-second overall limit covers thinking and answer together.
- **FR-028**: Rate-limit, conversation-busy, timeout, provider-unavailable, provider-busy, and internal-error responses MUST keep their existing messages and behavior. A reply with thinking MUST count as one message toward the per-user limit.
- **FR-029**: On any failure, the conversation memory MUST be restored to its state before the turn, as in 001. No thinking and no partial answer from the failed attempt MUST remain in memory.

**Contract and compatibility**

- **FR-030**: Before implementation, the API description in `001-prd.md` Section 8 and the stream event contract (`specs/001-tech-support-chat/contracts/sse-events.md`) MUST be updated to describe the `thinking` event. The update MUST cover its data format, its position relative to answer and terminal events (thinking may arrive before and between answer events, and never after the terminal event), and its absence when the switch is off (constitution Principle V).
- **FR-031**: All 001 and 002 requirements not changed by this spec MUST still be met.

### Key Entities *(include if feature involves data)*

- **Reply**: The assistant's response to one customer message. It extends the 001 Reply. It has an optional thinking part and an answer part, and it ends complete, interrupted, or failed.
- **Thinking**: The model's reasoning for one reply. Attributes: text (plain), state (streaming, finished, or stopped), duration in whole seconds once finished, and whether the customer currently has it expanded. It exists only on the customer's screen for the current session. It is never stored in conversation memory or anywhere else, and it is never sent back to the model.
- **Answer**: The final reply text for one reply. Attributes: text (Markdown source) and the 001 message status. It is the only assistant content stored in conversation memory.
- **Conversation memory entry**: For each completed turn, the customer's message and the answer text. It never contains thinking.
- **Thinking switch**: An operator configuration setting, on by default, that decides whether thinking is requested from the model and sent to clients.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Under normal load, the first visible output of a reply, thinking or answer, appears within 2 seconds of sending for at least 95% of customer messages.
- **SC-002**: In automated tests with thinking and answer output interleaved in any order, including thinking that arrives after the answer, 0 characters of thinking appear in the answer bubble or in stored conversation memory.
- **SC-003**: 100% of the existing 001 and 002 automated tests pass. A test may be changed only where this feature intentionally changes the expected output, which means assistant answers are now formatted, and the change must not weaken the test.
- **SC-004**: In an automated security test, model output containing `<img src=x onerror=alert(1)>` and `<script>alert(1)</script>` is shown as visible text in both the answer and the thinking bubble. The test finds 0 injected image or script elements and 0 script executions.
- **SC-005**: With thinking turned off, 100% of test replies contain no thinking output, and the reply shows no thinking bubble.
- **SC-006**: In accessibility tests, the thinking toggle can be opened and closed with the keyboard alone in 100% of runs, its reported expanded state matches what is shown in 100% of runs, and 0 characters of streaming thinking are inside the region that screen readers announce.
- **SC-007**: In 100% of simulated failures (timeout, provider unavailable, provider busy, dropped connection) during thinking and during answering, the customer sees the existing message and Retry on the answer bubble, and any thinking bubble shows "Stopped" or its finished label. After Retry, the new attempt shows no text from the failed attempt.
- **SC-008**: In a test set of at least 20 multi-turn troubleshooting conversations with thinking on, at least 90% of follow-up answers correctly use earlier answers, which matches 001 SC-002.
- **SC-009**: In tests, 100% of clickable links in answers open in a new tab with opener and referrer protection. 0 links with disallowed address types can be activated.
- **SC-010**: In tests, the Copy button reproduces the exact code block content in 100% of cases.
- **SC-011**: A client that predates this feature, receiving a reply that includes thinking, shows the complete answer with 0 characters of thinking in 100% of test runs.

## Assumptions

- The model and provider mark reasoning separately from the answer text, so the service can tell the two apart while streaming. This has not been verified for `gemma-4-26b-a4b-it` and must be confirmed with a live smoke test during planning. If the model cannot supply separate thinking, the chat behaves as described in User Story 2.
- The operator sets how much thinking the model may produce (the thinking budget or level) in configuration. Customers cannot change it.
- Thinking may add time before the answer starts. The 001 time limits (30 seconds to first output and 60 seconds overall) are unchanged, and a reply that thinks for too long ends with the existing timeout message.
- The time shown in "Thought for N seconds" is measured on the customer's device and does not need to match server timings exactly.
- Thinking bubbles stay on screen for the current session only. Reloaded chats show no thinking, and saving thinking or conversations is out of scope (feature 004).
- Markdown formatting covers the common GitHub-style subset: the elements listed in FR-016, plus emphasis, strong text, block quotes, and horizontal rules. Other extensions, such as math, diagrams, and footnotes, are shown as plain text.
- Customer messages are not formatted as Markdown and stay plain text, as in 001.
- The existing authentication, session, ownership, and rate-limit behavior from 002 is unchanged.
- Dependencies: the contract and PRD updates in FR-030 must be made before implementation. `CLAUDE.md` should then be updated to mention the thinking event, the separate bubble, the exclusion of thinking from memory, and the configuration switch, as listed in the constitution 2.1.0 follow-ups.
- Out of scope: saving thinking or conversations to a database, showing thinking for reloaded chats, customer control over the thinking budget, and formatting thinking as Markdown.
