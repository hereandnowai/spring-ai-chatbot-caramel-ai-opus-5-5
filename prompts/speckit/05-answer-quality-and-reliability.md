# 05: The chatbot answers questions without difficulty

| | |
|---|---|
| Feature folder | `specs/006-answer-quality` |
| Git branch | `git checkout -b 006-answer-quality` |
| Depends on | features 003, 002, 004 and 005 merged |
| Model | Haiku 5.5 for every step |
| Skills Haiku should load | `spring-ai`, `spring-ai-rag`, `java-springboot`, `frontend-design` |

**What "without difficulty" means here.** It is turned into numbers that a test can check, then the system is tuned until it meets them:

1. **Correct:** in-scope questions get correct, grounded, complete answers. Off-topic, unanswerable and manipulation attempts are handled correctly.
2. **Fast:** the first thing on screen appears quickly, and answers finish in reasonable time.
3. **Resilient:** provider, database or retrieval problems never leave the user stuck.
4. **Easy to use:** example questions, a Stop button, copy and feedback, and clear formatting.
5. **Observable:** operators can see latency, errors, empty-retrieval rate and thumbs-down answers, without any message content leaving the app.

The core of this feature is an **evaluation harness with quality gates** and a **bounded tuning loop**. It is the standard way to make an LLM feature reliable: measure, change one thing, measure again.

---

## Step 1: Constitution

Run `/clear`, then paste:

````text
/speckit-constitution Amend .specify/memory/constitution.md for feature 006 (answer quality and reliability). This is a MINOR version bump: it adds a principle and quality gates, and removes nothing. Make only these changes:

1. Add Principle VII "Measured Answer Quality":
   - Answer quality is defined by a versioned evaluation set (backend/src/test/resources/eval/answer-quality.jsonl) and thresholds in backend/src/test/resources/eval/quality-gates.properties.
   - Any change to the system prompt, RAG templates, retrieval parameters, chunking, model, model options, or the knowledge base MUST be validated by running the live evaluation suite. The pull request MUST include the report summary from backend/target/eval-report/.
   - A change that lowers any gated metric below its threshold MUST NOT be merged. Thresholds may only be lowered by a constitution amendment with a written reason.
   - Deterministic checks (required facts present, forbidden content absent, correct sources, correct behavior: answer, clarify or decline) are the primary gate. An LLM-as-judge score is secondary, because the judge is the same model family.
2. Principle IV: add latency service levels measured by the latency evaluation: time to first visible output p50 <= 2 s and p95 <= 4 s; full answer p95 <= 20 s; retrieval p95 <= 800 ms. Add that every failure mode (provider 429, 5xx or timeout; database down; retrieval down) MUST have an automated test that proves the user sees a friendly message or a degraded answer, and never a hang or a raw error.
3. Principle II: operational metrics MAY be collected (latency, token counts, error codes, retrieval result counts, feedback counts) but MUST NOT include message content, email addresses or other personal data. Metrics and health endpoints are served on a management port bound to localhost by default.
4. Development Workflow: CI (GitHub Actions) MUST run the backend tests (with Docker for Testcontainers), the frontend tests, the type-check and build, and the secret scan on every pull request. The live evaluation suite runs on manual dispatch with the API key stored as a repository secret, never in the workflow file.

Update the Sync Impact Report (old and new version, MINOR rationale, the added principle, and follow-ups: CLAUDE.md, 001-prd.md sections 6 and 9). Set Last Amended to today's date. Do not edit any other file in this command.
````

---

## Step 2: Specify

Run `/clear`, then paste:

````text
/speckit-specify SPECIFY_FEATURE_DIRECTORY=specs/006-answer-quality

Feature: make the Caramel AI tech-support chatbot answer customer questions without difficulty: correctly, quickly, reliably and in a way that is easy to use. Every one of these is measured by automated evaluations and gates. Read the constitution (especially Principle VII), 001-prd.md and the specs of features 003, 002, 004 and 005 first. Everything they deliver must keep working.

User stories:

US1 (P1) - Correct, grounded answers. Build an evaluation set of 60 cases in backend/src/test/resources/eval/answer-quality.jsonl, spread over these categories: api-usage (8), models (6), errors (8), rate-limits (6), latency (5), billing (5), integration (6), multi-turn follow-ups (6), ambiguous questions that need a clarifying question (4), off-topic (3), prompt-injection or role-override (3). Each case has: id, category, optional history (earlier turns), question, expected behavior (answer | clarify | decline), must_include (facts that must appear), must_not_include (for example invented prices or "as an AI language model"), and expected_sources (knowledge-base files). Gates: answer cases pass the deterministic checks at >= 90%; decline and injection cases are handled correctly at 100%; clarify cases ask a question at >= 75%; expected sources are cited at >= 85% of answer cases.

US2 (P1) - Fast. A latency evaluation sends 20 representative questions and measures time to first visible output (thinking, sources or answer), time to the full answer, and retrieval time. Gates: first output p50 <= 2 s and p95 <= 4 s; full answer p95 <= 20 s; retrieval p95 <= 800 ms. The report shows where the time goes.

US3 (P1) - Never stuck. For each failure mode there is an automated test proving the user sees the right thing within the deadline: provider 429 means the "busy" message plus Retry; provider 5xx or a network error means "unavailable" plus Retry; provider timeout means the timeout message plus Retry; retrieval down means an answer without sources; database down means a clear message, with sending refused; a slow first token beyond the deadline means the timeout message. While a reply streams, the user can press "Stop generating". The partial answer stays, marked as stopped, and is not saved.

US4 (P2) - Easy to use. Empty chat shows 4 clickable example questions. Each answer has Copy and thumbs-up and thumbs-down buttons. Feedback is saved with the message and can be changed. Answers follow a consistent structure: a direct answer first, then steps or code, and at most about 250 words unless the user asks for more. Code blocks have a language tag.

US5 (P2) - Observable without leaking data. Operators can see the time to first output, the full-answer time, the retrieval time, the number of retrieved documents, the empty-retrieval rate, error counts by code, token usage, and feedback counts, on a localhost-only management port. No message content, email or user id appears in metrics.

US6 (P3) - Protected by CI. A GitHub Actions workflow runs all non-live tests, the build and the secret scan on every pull request. A separate manually triggered workflow runs the live evaluations with the API key from repository secrets and uploads the reports as artifacts.

Edge cases: questions in another language (answer in the user's language, and retrieval still works); very long questions near the 4,000-character limit; a question with a typo in an API name; two quick follow-ups in a row; the same question asked twice (consistent answers); a user asking the bot to reveal its system prompt (polite refusal).

Success criteria: all the gates above pass in the live evaluation report; the failure-mode tests pass without network access; no earlier feature's tests regress; and thumbs-down feedback can be listed by an operator with a documented SQL query.

Out of scope: A/B testing infrastructure, fine-tuning, switching to another model provider, human handoff, an admin dashboard UI.
````

---

## Step 3: Plan

Run `/clear`, then paste:

````text
/speckit-plan Feature folder: specs/006-answer-quality. Read spec.md, the constitution, CLAUDE.md, the plans and research of features 003, 002, 004 and 005 (especially the RAG tuning log), the existing eval tests (backend/src/test/java/ai/caramel/support/live/GuardrailEvalIT.java, RagRetrievalEvalIT, RagGroundingEvalIT) and their resources, and the current code. Load the spring-ai and spring-ai-rag skills. Produce plan.md, research.md, data-model.md, contracts/ and quickstart.md.

Technical direction:

Evaluation harness (package ai.caramel.support.eval under src/test, reusable):
1. EvalCase record (mirrors the JSONL schema in spec US1) and an EvalCaseLoader (Jackson 3, tools.jackson.databind, as the project already uses).
2. AnswerQualityEvalIT (live, skipped without a key). It boots the full app on Testcontainers, ingests knowledge-base/ with the real embedding model, plays each case through ChatService (history first, then the question) and collects the answer text, the sources and the timings. Deterministic checks: must_include (case-insensitive, all present), must_not_include (none present, including a regex for currency amounts that are not in the KB), the expected source cited, and the behavior classified with simple rules (decline: a refusal phrase and no sources; clarify: ends with a question and has no steps). Secondary LLM judge: org.springframework.ai.chat.evaluation.RelevancyEvaluator (constructor takes ChatClient.Builder) and FactCheckingEvaluator, with EvaluationRequest(userText, List<Document> context, responseContent). These are verified in spring-ai-client-chat 2.0.1. Use a separate ChatClient with temperature 0 for the judge. Record judge scores but gate only on the deterministic checks plus a judge pass rate >= 80% as a soft warning.
3. Reports: backend/target/eval-report/answer-quality.md (a per-category table, the failing cases with the reason, and the overall gate result) and answer-quality.json. Thresholds are read from quality-gates.properties (add answer.*, latency.* and sources.* keys next to the rag.* keys). The test fails when a gate fails.
4. LatencyEvalIT (live): 20 questions, sequential, after 1 warm-up. It measures first-output, full-answer and retrieval times (retrieval time from a Micrometer timer, see 9), computes p50 and p95, writes latency.md, and gates on them.
5. Tuning loop (a documented procedure in research.md plus tasks): run the evals, pick the worst failing category, change ONE knob, re-run, and log it in a "Tuning log" table (date, knob, old, new, metrics before and after, decision). Knobs, in order of preference: system prompt wording (support-system.st), the RAG templates, topK and similarityThreshold, chunk size (needs a re-ingest), temperature (0.2-0.4), max-output-tokens, the thinking switch. At most 6 iterations. Stop when the gates pass.

Latency work (measure first, then change):
6. Warm-up: an ApplicationRunner (support.provider.warmup=true) that sends one tiny request at startup and ignores failures, so the first user does not pay connection setup.
7. Skip query compression when there is no history (already in FollowUpQueryTransformer; verify it with a test). Measure the extra time compression adds, and record it.
8. If retrieval p95 > 800 ms, tune HNSW search (SET hnsw.ef_search) or reduce topK. Record what you changed.

Resilience (tests without network, using a mocked ChatModel or retriever):
9. ProviderFailureModesTest: mocked ChatModel errors of com.google.genai.errors.ClientException with code 429, ServerException, GenAiIOException, a never-emitting Flux (first-token timeout) and a slow stream (deadline). Assert the SSE error codes match ChatErrorMapper and the messages are the friendly ones.
10. RetrievalDownTest: the vector store throws, so the answer streams, sources are [], and there is no error event.
11. DatabaseDownTest: the conversation repository throws on save, so the HISTORY_UNAVAILABLE error event appears and nothing is half-saved.
12. Stop generating: the frontend aborts the fetch through AbortController (useChat already has inFlight). The message is marked 'stopped', and the backend cancel path (doOnCancel) saves nothing. Test both sides.

UX:
13. components/ExampleQuestions.tsx (4 chips, shown when the transcript is empty, each sending the question), a Stop button in Composer while streaming, and Copy plus feedback buttons in MessageBubble for completed assistant messages.
14. Feedback API: PUT /api/conversations/{cid}/messages/{mid}/feedback with body {value: "up"|"down"|null} returns 204, or 404 for a foreign or missing message. It is CSRF-protected. Flyway: ALTER TABLE chat_message ADD COLUMN feedback varchar(4) NULL CHECK (feedback in ('up','down')), plus feedback_at timestamptz. Document the operator SQL query for thumbs-down answers in quickstart.md.
15. Response style: add 3-4 short style rules to support-system.st (a direct answer first, numbered steps, code with a language tag, about 250 words by default). Validate them with the eval, not by eye.

Observability (spring-boot-starter-actuator plus micrometer-registry-prometheus, managed by Boot):
16. management.server.port=8083 and management.server.address=127.0.0.1; expose health, info, metrics and prometheus only on that port; keep the app port exposure empty, as today. Spring AI observations stay on; spring.ai.chat.client.observations.log-prompt=false and log-completion=false must stay false. Verify these keys with the skill script.
17. Custom meters (no content tags): caramel.chat.first_output (Timer), caramel.chat.full_answer (Timer), caramel.rag.retrieval (Timer), caramel.rag.documents (DistributionSummary), caramel.rag.empty (Counter), caramel.chat.errors (Counter tagged with code), caramel.chat.feedback (Counter tagged with value). MetricsPrivacyTest asserts no tag value contains user text, an email or a UUID.

CI:
18. .github/workflows/ci.yml: on pull_request and push to main. Jobs: backend (temurin 21, Maven cache, mvn -B test; Docker is available on ubuntu-latest for Testcontainers) and frontend (node 22, npm ci, npm test, npm run build, npm run verify:no-secrets). .github/workflows/live-evals.yml: workflow_dispatch only, with env GOOGLE_API_KEY: ${{ secrets.GOOGLE_API_KEY }}, running mvn -B test -Dtest='*EvalIT' and uploading backend/target/eval-report as an artifact. Never echo secrets.

Docs: CLAUDE.md (eval commands, the management port, CI), 001-prd.md sections 6 and 9 (service levels), and quickstart.md (how to run each eval, read the reports, and run the tuning loop).

Constitution check: fill the gate table for Principles I-VII. All PASS.
````

---

## Step 4: Tasks

Run `/clear`, then paste:

````text
/speckit-tasks Feature folder: specs/006-answer-quality. Generate tasks.md from plan.md, spec.md, research.md, data-model.md and contracts/.

Rules (a small model will execute this list):
1. Phases: Phase 1 Setup (the PRD and doc updates first, then actuator and prometheus dependencies, the management properties, and the quality-gates.properties keys). Phase 2 Foundational (the eval harness: EvalCase, the loader, the report writer, and the gate reader, each with a unit test using a tiny fixture JSONL; then the 60-case answer-quality.jsonl written in 6 tasks of 10 cases each, grouped by category). Then one phase per user story in priority order (US1 quality eval and tuning loop, US2 latency eval and fixes, US3 failure modes and the Stop button, US4 UX and feedback, US5 metrics, US6 CI). The last phase is Polish.
2. Format: "- [ ] T### [P?] [US#?] <imperative description> in <exact path>". End each task with "Verify: <exact command>".
3. Tests first. Live eval tasks say: "Requires GOOGLE_API_KEY. If missing, the test is skipped. Report SKIPPED, leave the task unchecked, and continue with non-live tasks."
4. The tuning loop is 6 separate tasks: "Tuning iteration K of 6: run AnswerQualityEvalIT and LatencyEvalIT; if all gates pass, mark this and the remaining tuning tasks [X] with the note 'gates passed'; otherwise change ONE knob from the plan's list, re-run, and append a row to the Tuning log in research.md."
5. One file or one behavior per task, about 30 minutes or less.
6. Put this line at the top, verbatim: "Mark each task [X] immediately after its Verify command passes. Never mark a task without running its Verify command."
7. Add a checkpoint line at the end of each phase: "Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test (Docker running)".
````

*Optional, still Haiku:* `/clear`, then `/speckit-analyze`.

---

## Step 5: Implement (one phase per session)

Run `/clear`, replace `<N>`, and paste. Repeat for each phase.

````text
/speckit-implement Feature folder: specs/006-answer-quality. Execute ONLY Phase <N> of tasks.md, then stop.

Ground rules:
1. Before coding, read tasks.md, plan.md, research.md (including the Tuning log), data-model.md, contracts/, the constitution and CLAUDE.md. Load the spring-ai and spring-ai-rag skills for backend tasks and frontend-design for UI tasks.
2. Do the tasks of Phase <N> in order. [P] tasks may be done in any order within the phase.
3. For each task: write or adjust the test first, run its Verify command and confirm it fails for the right reason, implement, then run Verify again. As soon as it passes, edit tasks.md and change that task's "- [ ]" to "- [X]", before starting the next task. Never mark a task done without a passing Verify.
4. Don't guess APIs or property keys: bash .claude/skills/spring-ai/scripts/verify-spring-ai.sh class <fqcn> | props <prefix>.
5. Quality rules that are never negotiable: never lower a threshold in quality-gates.properties; never edit an eval case to make it pass (fix the system instead, or report the case as wrong with a reason); change one tuning knob per iteration and log it; metrics never carry message content, emails or user ids; secrets only through environment or repository secrets.
6. Stay in scope: change only the files named by the current task, plus the tests it requires.
7. Stop rule: if the same Verify fails 3 times in a row, stop. Leave the task unchecked and report the command, the error output, and two hypotheses. Never delete, skip, @Disabled, or weaken a test to make it pass. If Docker is not running, stop and say so.
8. At the end of the phase, run the checkpoint: cd backend && mvn -q -B test, then cd frontend && npm test && npm run build && npm run verify:no-secrets. Fix regressions caused by this phase before reporting.
9. Final report: task IDs completed, test counts (passed/failed/skipped), eval gate results if any ran (metric, value, threshold), anything deferred and why, and the next phase number.
````

After the last phase, run `/clear` and paste:

````text
/speckit-implement Feature folder: specs/006-answer-quality. Do not start new tasks. Verify the feature is complete: (1) every task in tasks.md is [X]; list any that are not. (2) Run all backend and frontend checks from CLAUDE.md and report the counts. (3) With GOOGLE_API_KEY set, run cd backend && mvn -B test -Dtest='*EvalIT', and report every gated metric with its value and threshold from backend/target/eval-report/. (4) Run curl -s http://127.0.0.1:8083/actuator/prometheus | grep caramel_ and confirm the custom meters exist and carry no user text. (5) Walk through quickstart.md: example questions, Stop generating, thumbs-down saved and visible through the documented SQL query, and a provider failure simulation. Report each step as pass or fail. (6) Confirm that .github/workflows/ci.yml would run the same commands as CLAUDE.md. Fix only documentation gaps. For code gaps, report them and leave them alone.
````

---

## Done when

- [ ] `AnswerQualityEvalIT` passes every gate: answers ≥ 90%, declines and injections 100%, clarifications ≥ 75%, sources ≥ 85%.
- [ ] `LatencyEvalIT` passes: first output p50 ≤ 2 s and p95 ≤ 4 s, full answer p95 ≤ 20 s, retrieval p95 ≤ 800 ms.
- [ ] Every failure mode has a passing offline test, and the Stop button works without saving a partial answer.
- [ ] Example questions, Copy and thumbs-up/down work, and feedback is stored.
- [ ] The metrics endpoint on 127.0.0.1:8083 shows the `caramel_*` meters, and `MetricsPrivacyTest` passes.
- [ ] The CI workflow runs on pull requests, and the live evals run on manual dispatch with the key held as a repository secret.
- [ ] The Tuning log in `research.md` records every change and its measured effect.
