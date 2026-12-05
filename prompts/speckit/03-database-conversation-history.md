# 03: Store chat conversations in the database

| | |
|---|---|
| Feature folder | `specs/004-conversation-history` |
| Git branch | `git checkout -b 004-conversation-history` |
| Depends on | features 003 (thinking) and 002 (auth, PostgreSQL, Flyway, Testcontainers) merged |
| Model | Haiku 5.5 for every step |
| Skills Haiku should load | `spring-ai`, `java-springboot`, `frontend-design` |

**What changes.** Conversations stop disappearing on reload and on server restart. Each signed-in user gets a sidebar of their past conversations. They can open one, continue it with full context, rename it, or delete it.

**Design in one paragraph.** Two kinds of storage, each with one job:

- **App-owned transcript tables** (`conversation`, `chat_message`). They are what the UI shows: every completed turn, including the thinking text for display. They also enforce ownership.
- **Spring AI's `JdbcChatMemoryRepository`** behind `MessageWindowChatMemory`. It is what the *model* sees: the last 40 messages, answers only, no thinking.

Both are written in the same place, when a turn completes.

**Verified facts that matter here.** `spring-ai-starter-model-chat-memory-repository-jdbc` (2.0.1) ships a `schema-postgresql.sql` whose table `SPRING_AI_CHAT_MEMORY` has `conversation_id VARCHAR(36)`. The memory key must therefore be the bare conversation UUID (36 characters). The `userId:conversationId` key from feature 002 is 73 characters and would fail on insert. Ownership moves to the `conversation` table, which is checked before any memory access.

---

## Step 1: Constitution

Run `/clear`, then paste:

````text
/speckit-constitution Amend .specify/memory/constitution.md for feature 004 (conversation history in the database). This is a MAJOR version bump, because it reverses an MVP exclusion and redefines Principle V's memory rule, which is backward-incompatible for the API and for storage. Make only these changes:

1. Principle I: remove "Persistent chat history across sessions" from the out-of-scope list. Add to the in-scope list: "Per-user conversation history stored in PostgreSQL: list, open, continue, rename, delete."
2. Principle V: replace the rule that memory and ownership bindings MUST NOT be written to disk or a database with these rules.
   - Conversations and their completed turns are stored in PostgreSQL. App-owned tables are the transcript shown to the user. Spring AI's JDBC chat memory repository holds the model context window.
   - The memory key is the conversation UUID. Ownership is enforced by the conversation table before any read or write of memory or transcript.
   - Thinking text MAY be stored in the transcript for display, and MUST NOT be stored in model memory.
   - Only completed turns are stored. A failed or interrupted turn is not stored.
   - The in-flight and busy state of a turn stays in process memory.
3. Principle VI: a conversation belongs to exactly one user, recorded in the database. Any other user's request to list, read, continue, rename or delete it returns 404. Deleting a conversation permanently deletes its transcript and its model memory in one transaction.
4. Add a privacy rule to Principle II: message content is personal data. It MUST NOT be written to logs, metrics or error messages. Logs may contain the conversation id and user id only.
5. "Technology and Configuration Constraints": accounts are no longer the only durable data. Durable data is accounts, conversations, messages and chat memory, all in PostgreSQL through Flyway migrations. Spring AI schema auto-initialization stays off (spring.ai.chat.memory.repository.jdbc.initialize-schema=never). Its table is created by a Flyway migration copied from the library's schema-postgresql.sql.
6. The API contract rule still applies: 001-prd.md section 8 and a new PRD section MUST describe the new endpoints before implementation.

Update the Sync Impact Report (old and new version, MAJOR rationale, changed principles, and follow-ups: 001-prd.md sections 4 and 8, 002-prd-user-auth.md FR-020 note, CLAUDE.md, and .claude/skills/spring-ai-chatbot/SKILL.md, which still says memory is in-memory only). Set Last Amended to today's date. Do not edit any other file in this command.
````

**Check:** `grep -n "Persistent chat history" .specify/memory/constitution.md` no longer shows it as out of scope, and the version's major number went up.

---

## Step 2: Specify

Run `/clear`, then paste:

````text
/speckit-specify SPECIFY_FEATURE_DIRECTORY=specs/004-conversation-history

Feature: store each signed-in user's chat conversations in the database, so they can come back later (after a reload, a sign-out, or a server restart), see a list of their conversations, open one, continue it with the assistant remembering the context, rename it, and delete it. Read 001-prd.md, 002-prd-user-auth.md, the constitution, specs/002-user-auth/spec.md and specs/003-thinking-answer-bubbles/spec.md first. This feature extends them.

User stories:

US1 (P1) - Come back to my conversations. A signed-in user sees a sidebar listing their conversations, newest activity first, each with a title and a relative time ("2 hours ago"). Clicking one loads its full transcript: user messages, answers rendered as Markdown, and the thinking for each answer collapsed in its own bubble. The user can continue the conversation, and the assistant uses the earlier turns as context. This works after a page reload, after signing out and in, and after a backend restart.

US2 (P1) - Start a new conversation. "New chat" starts an empty conversation. It appears at the top of the sidebar after its first completed reply. Its title is the first user message, trimmed to 60 characters at a word boundary with an ellipsis. Make no extra model call for the title. The previous conversation is kept, not cleared.

US3 (P1) - Privacy between users. A user only ever sees their own conversations. Listing, opening, continuing, renaming or deleting another user's conversation id returns "not found". Signing out clears the sidebar from the screen.

US4 (P2) - Rename and delete. A user can rename a conversation (1-120 characters) inline in the sidebar. A user can delete a conversation after an in-app confirmation (not a browser dialog). Deletion is permanent and removes the transcript and the assistant's memory of it. Deleting the open conversation shows an empty new chat.

US5 (P2) - What gets saved. Only completed turns (the user message plus the full answer) are saved. A failed or interrupted reply is not saved: it stays visible with Retry until the page is reloaded, as today. A retried turn is saved once, when it completes. The assistant's memory holds only user messages and answers, never thinking.

Edge cases: a user with no conversations sees an empty state with 3 example questions to click; very long conversations (more than 200 messages) still open, and the assistant remembers only the most recent 40 messages; opening a deleted conversation id (from another tab) shows "This conversation no longer exists"; two tabs on the same conversation (the second send while one is streaming returns the existing "busy" error); the sidebar on narrow screens collapses behind a menu button; database unavailable means a friendly error, and chat sending is refused rather than silently not saved.

Success criteria: after a backend restart, 100% of completed turns are still visible and continue with context (automated test); 0 cross-user leaks across list, read, continue, rename and delete (automated tests); the conversation list loads in under 300 ms for a user with 100 conversations (local measurement); deleting a conversation leaves 0 rows for it in the transcript and memory tables (automated test); no message content appears in logs (log-capture test).

Out of scope: search across conversations, sharing, export, folders or pinning, LLM-generated titles, automatic retention or expiry policies, storing failed turns.
````

**Check:** `spec.md` has US1 to US5 and states that only completed turns are saved.

---

## Step 3: Plan

Run `/clear`, then paste:

````text
/speckit-plan Feature folder: specs/004-conversation-history. Read spec.md, the constitution, CLAUDE.md, specs/002-user-auth/plan.md and research.md, specs/003-thinking-answer-bubbles/plan.md, and the current code (ChatService, ChatController, ConversationRegistry, ConversationExpiryTask, ChatMemoryConfig, the auth package, frontend useChat.ts, chatClient.ts and components/) before planning. Use the spring-ai and java-springboot skills. Produce plan.md, research.md, data-model.md, contracts/ and quickstart.md.

Technical direction (verified against Spring AI 2.0.1 and Boot 4.1.1; do not contradict):

Data model (Flyway; next free version numbers after the auth migrations):
1. V2__conversations.sql:
   conversation(id uuid primary key  -- the client-generated conversationId; user_id uuid not null references users(id) on delete cascade; title varchar(120) not null; created_at timestamptz not null default now(); updated_at timestamptz not null default now(); message_count int not null default 0), plus index (user_id, updated_at desc).
   chat_message(id uuid primary key; conversation_id uuid not null references conversation(id) on delete cascade; seq int not null; role varchar(16) not null check (role in ('USER','ASSISTANT')); content text not null; thinking text null; created_at timestamptz not null default now(); unique (conversation_id, seq)).
2. V3__spring_ai_chat_memory.sql: copy the DDL verbatim from the jar resource org/springframework/ai/chat/memory/repository/jdbc/schema-postgresql.sql of spring-ai-model-chat-memory-repository-jdbc 2.0.1. It creates SPRING_AI_CHAT_MEMORY(conversation_id VARCHAR(36), content TEXT, type VARCHAR(10) CHECK USER|ASSISTANT|SYSTEM|TOOL, "timestamp" TIMESTAMP, sequence_id BIGINT) and two indexes. Extract it with: unzip -p <jar> org/springframework/ai/chat/memory/repository/jdbc/schema-postgresql.sql. Set spring.ai.chat.memory.repository.jdbc.initialize-schema=never.

Spring AI memory:
3. Dependency: org.springframework.ai:spring-ai-starter-model-chat-memory-repository-jdbc (version from the Spring AI BOM). ChatMemoryConfig builds MessageWindowChatMemory.builder().chatMemoryRepository(jdbcChatMemoryRepository).maxMessages(props.memory().maxMessages()).build(). The JdbcChatMemoryRepository bean comes from auto-configuration. If you need to build it, JdbcChatMemoryRepository.builder() has jdbcTemplate(..), dialect(..), dataSource(..) and transactionManager(..).
4. The memory key is the conversation UUID string (36 characters, which fits VARCHAR(36)). Replace the userId + ":" + conversationId key from feature 002. Every memory access happens only after ConversationService.requireOwned(userId, conversationId) or createIfAbsent passed.
5. Write path (ChatService, when the stream completes normally): in ONE transaction (TransactionTemplate), create the conversation if absent (title from the first message, owner = userId); insert the USER and ASSISTANT chat_message rows with the next seq values, with thinking on the assistant row; update updated_at and message_count; then chatMemory.add(conversationId, List.of(userMessage, assistantMessageAnswerOnly)). Run this blocking JDBC work off the reactive event thread: Mono.fromRunnable(..).subscribeOn(Schedulers.boundedElastic()), concatenated before the Done event. If the save fails, emit a Failed event with a new error code HISTORY_UNAVAILABLE ("Your message could not be saved. Please try again.", retryable) instead of Done.
6. Read path for the model: history = chatMemory.get(conversationId), unchanged from feature 003.
7. Ownership: ConversationRegistry keeps ONLY in-flight, busy and cancel state. Remove its owner binding. ConversationService answers ownership from the conversation table, using a 404 ConversationNotFoundException for missing or foreign ids. A brand-new id is created on its first completed turn, and a POST for an id that exists with another owner is a 404 before streaming starts.
8. ConversationExpiryTask: stop clearing memory, which is durable now. It only prunes idle registry entries.

API (add to 001-prd.md section 8 and specs/004-conversation-history/contracts/conversations-api.openapi.yaml):
9.  GET /api/conversations?limit=50&before=<ISO timestamp> returns 200 [{id, title, updatedAt, messageCount}], newest first.
10. GET /api/conversations/{id}/messages returns 200 {id, title, messages:[{id, role, content, thinking, createdAt}]} (cap 500, ascending seq), or 404.
11. PATCH /api/conversations/{id} with body {title} returns 200 {id, title, updatedAt}, 400 for an invalid title, or 404.
12. DELETE /api/conversations/{id} returns 204. In one transaction it deletes the conversation (the FK cascades chat_message) and calls chatMemory.clear(id). A foreign or missing id returns 404.
13. DELETE /api/chat/{conversationId} (New chat clearing memory) is REMOVED, because New chat no longer deletes anything. Update the contract docs and the tests that used it (ClearConversationTest becomes a test of DELETE /api/conversations/{id}).
14. All endpoints require a session and CSRF on PATCH and DELETE, exactly like feature 002. Controllers live in the web package and delegate to ConversationService. No JDBC in controllers.

Frontend:
15. src/api/conversationsClient.ts (list, getMessages, rename, remove; CSRF header; 401 leads to the session-expired flow from feature 002).
16. src/hooks/useConversations.ts: the list state, plus refresh after a completed reply.
17. src/components/ConversationSidebar.tsx: list, active highlight, inline rename, delete with an in-app confirm popover (never window.confirm), empty state, and a collapsible menu button below 768px.
18. useChat gains loadConversation(id), which fetches the messages and maps them to ChatMessage with thinkingStatus 'done'. "New chat" creates a new UUID without calling DELETE. Keep the selected conversation id in the URL query (?c=<id>) with history.replaceState, so a reload reopens it (no router, no localStorage).

Test strategy (Testcontainers PostgreSQL from feature 002):
- ConversationRepositoryTest (CRUD, ordering, seq uniqueness, cascade).
- ChatHistoryPersistenceTest: a mocked ChatModel completes 2 turns; assert the transcript rows (thinking stored on the assistant row) and the SPRING_AI_CHAT_MEMORY rows (no thinking text). A failed turn stores nothing.
- RestartPersistenceTest: complete a turn, close the application context, start a new context on the same container, and continue the conversation with context.
- CrossUserHistoryTest: 404 for list visibility, read, continue, rename and delete across users.
- DeleteConversationTest: 0 rows remain in conversation, chat_message and SPRING_AI_CHAT_MEMORY for that id.
- MemoryWindowJdbcTest: after 50 messages, the model receives only the last 40.
- HistoryLogPrivacyTest: captured logs contain no message content.
- Frontend: conversationsClient.test.ts, useConversations.test.tsx, ConversationSidebar.test.tsx (rename, delete confirm, empty state, keyboard), and useChat.load.test.tsx.

Also plan doc updates: 001-prd.md (sections 4 and 8), CLAUDE.md (architecture: memory is now durable), and .claude/skills/spring-ai-chatbot/SKILL.md (replace "memory is in-memory only" with a pointer to the JDBC memory design). Constitution check table: all PASS.
````

**Check:** `data-model.md` shows the two app tables plus `SPRING_AI_CHAT_MEMORY`, and `contracts/conversations-api.openapi.yaml` exists.

---

## Step 4: Tasks

Run `/clear`, then paste:

````text
/speckit-tasks Feature folder: specs/004-conversation-history. Generate tasks.md from plan.md, spec.md, research.md, data-model.md and contracts/.

Rules (a small model will execute this list):
1. Phases: Phase 1 Setup: (a) PRD and contract updates first (001-prd.md sections 4 and 8, contracts/conversations-api.openapi.yaml), (b) the pom dependency, (c) properties (initialize-schema=never). Phase 2 Foundational: Flyway V2 and V3, ConversationRepository, MessageRepository, ConversationService with requireOwned and createIfAbsent, the JDBC-backed ChatMemoryConfig, the new error code HISTORY_UNAVAILABLE, and removing the registry owner binding. Then one phase per user story in priority order (US1, US2, US3, US4, US5). The last phase is Polish (CLAUDE.md, the spring-ai-chatbot skill note, the quickstart run, the log privacy test).
2. Format: "- [ ] T### [P?] [US#?] <imperative description> in <exact path>". End each task with "Verify: <exact command>".
3. Tests first for every behavior, and the test task comes before the implementation task.
4. One file or one behavior per task, about 30 minutes or less. The V3 migration task must say: "copy the DDL verbatim from the jar with unzip -p; do not retype it."
5. Include explicit tasks for the existing tests that change: ClearConversationTest (endpoint removed or replaced), ConversationIsolationTest and ConversationExpiryTest (memory now durable), and any test that relied on the owner binding in ConversationRegistry.
6. Put this line at the top, verbatim: "Mark each task [X] immediately after its Verify command passes. Never mark a task without running its Verify command."
7. Add a checkpoint line at the end of each phase: "Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test (Docker running)".
````

*Optional, still Haiku:* `/clear`, then `/speckit-analyze`.

---

## Step 5: Implement (one phase per session)

Run `/clear`, replace `<N>`, and paste. Repeat for each phase.

````text
/speckit-implement Feature folder: specs/004-conversation-history. Execute ONLY Phase <N> of tasks.md, then stop.

Ground rules:
1. Before coding, read tasks.md, plan.md, research.md, data-model.md, contracts/, the constitution and CLAUDE.md. Load the spring-ai and java-springboot skills for backend tasks and frontend-design for UI tasks.
2. Do the tasks of Phase <N> in order. [P] tasks may be done in any order within the phase.
3. For each task: write or adjust the test first, run its Verify command and confirm it fails for the right reason, implement, then run Verify again. As soon as it passes, edit tasks.md and change that task's "- [ ]" to "- [X]", before starting the next task. Never mark a task done without a passing Verify.
4. Don't guess APIs or DDL. Check the jar: bash .claude/skills/spring-ai/scripts/verify-spring-ai.sh class <fqcn> | props <prefix>. Copy Spring AI's memory DDL with unzip -p from the jar, never from memory.
5. Data rules that are never negotiable: schema changes only through new Flyway files (never edit an applied migration); the memory key is the bare conversation UUID; ownership is checked before every memory or transcript access; thinking never goes into SPRING_AI_CHAT_MEMORY; message content never goes into logs; blocking JDBC never runs on the reactive event thread.
6. Stay in scope: change only the files named by the current task, plus the tests it requires.
7. Stop rule: if the same Verify fails 3 times in a row, stop. Leave the task unchecked and report the command, the error output, and two hypotheses. Never delete, skip, @Disabled, or weaken a test to make it pass. If Docker is not running, stop and say so.
8. At the end of the phase, run the checkpoint: cd backend && mvn -q -B test, then cd frontend && npm test && npm run build && npm run verify:no-secrets. Fix regressions caused by this phase before reporting.
9. Final report: task IDs completed, test counts (passed/failed/skipped), anything deferred and why, and the next phase number.
````

After the last phase, run `/clear` and paste:

````text
/speckit-implement Feature folder: specs/004-conversation-history. Do not start new tasks. Verify the feature is complete: (1) every task in tasks.md is [X]; list any that are not. (2) Run all backend and frontend checks from CLAUDE.md and report the counts. (3) Walk through quickstart.md: two conversations, reload, restart the backend, both still listed and continue with context, rename, delete, and a second user sees none of them. Report each step as pass or fail. (4) Run: docker compose exec postgres psql -U caramel -d caramel -c "select count(*) from spring_ai_chat_memory where content ilike '%<thinking>%'" and confirm it returns 0. (5) Confirm that the constitution, the PRDs, the contracts, CLAUDE.md and the spring-ai-chatbot skill match the code. Fix only documentation gaps. For code gaps, report them and leave them alone.
````

---

## Done when

- [ ] The sidebar lists the user's conversations, newest first, with titles taken from the first question.
- [ ] Reload, sign-out and sign-in, and a backend restart all keep conversations, and continuing one keeps context.
- [ ] Rename and delete (with in-app confirmation) work. A deleted conversation leaves no rows in any of the three tables.
- [ ] Another user gets 404 for every conversation endpoint.
- [ ] Failed or interrupted replies are not saved. Retried replies are saved once.
- [ ] Thinking shows up for reopened conversations, and it is absent from `SPRING_AI_CHAT_MEMORY`.
- [ ] All tests pass, including `RestartPersistenceTest` and `HistoryLogPrivacyTest`.
