# 02: Authentication with sign-up and sign-in

| | |
|---|---|
| Feature folder | `specs/002-user-auth` (already exists; this run **refreshes** it) |
| Git branch | `git checkout -b 002-user-auth` |
| Depends on | feature 003 (thinking bubbles) merged |
| Model | Haiku 5.5 for every step |
| Skills Haiku should load | `spring-ai`, `java-springboot`, `frontend-design` |
| New prerequisite | Docker Desktop running (PostgreSQL in Docker Compose; Testcontainers in tests) |

**Starting point.** This repository already has a complete auth spec, plan and research in `specs/002-user-auth/` (Argon2id, a server-side session cookie, CSRF, 404-on-foreign-conversation, per-user rate limits). All 119 tasks are unchecked and there is no auth code yet. Those documents are good, so this run keeps their decisions and changes three things:

1. **PostgreSQL everywhere** instead of an H2 file. Features 004 and 005 need PostgreSQL (chat history, then pgvector), so it starts here. Development uses Docker Compose, tests use Testcontainers, and the schema is owned by Flyway migrations.
2. **Password reset moves out of scope** (User Story 6 becomes "future"). It needs an email provider that has not been chosen, and the requirement is sign-up and sign-in.
3. **Fresh, smaller tasks** that a small model can execute one phase at a time.

`/speckit-specify` and `/speckit-plan` rewrite `spec.md` and `plan.md` from the templates. The prompts tell Haiku to read the old versions first and carry everything forward. Git keeps the originals if you want to compare (`git diff specs/002-user-auth`).

---

## Step 1: Constitution

Run `/clear`, then paste:

````text
/speckit-constitution Amend .specify/memory/constitution.md for feature 002 (user authentication, refreshed). This is a MINOR version bump: it resolves open TODOs and adds technology constraints, and removes no principle. Keep every existing principle. Make only these changes:

1. Resolve TODO(USER_STORE). User accounts are stored in PostgreSQL 17 in every environment. Local development runs the database from a Docker Compose file at the repository root (compose.yaml), using the image pgvector/pgvector:pg17 so later features can use the vector extension without changing images. Automated tests use Testcontainers with the same image. H2 and other embedded databases MUST NOT be used.
2. Add to "Technology and Configuration Constraints": the database schema is created and changed ONLY by versioned Flyway migrations in backend/src/main/resources/db/migration (V1__..., V2__...). Hibernate DDL auto-generation and library schema auto-initialization MUST be turned off. Database connection settings come from .env (DB_URL, DB_USERNAME, DB_PASSWORD), with placeholders in .env.example.
3. Principle VI: record these decisions. The session is a server-side servlet session carried by the HttpOnly cookie (no JWT). The lifetime is 8 hours idle and 7 days absolute. Password reset is out of scope for this iteration and moves to the out-of-scope list as "Password reset by email (future)". Baseline bot sign-up mitigation for now is a per-IP sign-up limit (5 per hour). Email verification and CAPTCHA stay out of scope and MUST be revisited before any public deployment with open registration.
4. Add to "Development Workflow and Quality Gates": backend tests need a running Docker engine (Testcontainers). CLAUDE.md MUST say so and list the docker compose commands.

Update the Sync Impact Report (old and new version, rationale, changed sections, and follow-ups: 002-prd-user-auth.md section 13 open questions, CLAUDE.md, .env.example). Set Last Amended to today's date. Do not edit any other file in this command. List the follow-ups instead.
````

**Check:** the constitution no longer contains `TODO(USER_STORE)` and names PostgreSQL, Flyway and Testcontainers.

---

## Step 2: Specify (refresh the existing spec)

Run `/clear`, then paste:

````text
/speckit-specify SPECIFY_FEATURE_DIRECTORY=specs/002-user-auth

This REFRESHES the existing feature, it does not start a new one. BEFORE you overwrite anything, read the current files in specs/002-user-auth/ (spec.md, research.md, plan.md, data-model.md, contracts/auth-api.openapi.yaml, contracts/chat-api-auth-changes.md), 002-prd-user-auth.md and the constitution. Then write the new spec.md and carry forward, with the same IDs and wording unless changed below: User Stories 1-5 with all of their acceptance scenarios, FR-001 to FR-024 and FR-028 to FR-031, all success criteria, the edge cases, and the clarifications.

Feature: email and password sign-up and sign-in for the Caramel AI tech-support chat, so that only signed-in users can use the chatbot. Every chat endpoint requires a session. Sessions survive page reloads. Sign-out ends the session on the server. Each user's conversations are private. Rate limits are per user for chat, and per address and per account for sign-in and sign-up.

Changes compared with the old spec:
1. User Story 6 (password reset) and FR-025 to FR-027 move to an "Out of scope (future)" section. Keep their text there for later. Remove the "Forgot password?" link from the UX scenarios, or show it as disabled text that says "Contact support to reset your password". Choose the disabled-text option.
2. The account store is PostgreSQL (see the constitution). Accounts survive restarts. Sessions, conversation ownership and chat memory still live in process memory for this feature (feature 004 persists conversations).
3. The chat already streams a separate `thinking` SSE event (feature 003). Auth MUST NOT change the SSE event formats. A session that expires mid-stream is handled as described in FR-015.
4. Add an explicit acceptance scenario for each of the four tests the constitution requires: 401 for unauthenticated POST /api/chat and DELETE /api/chat/{id}; 404 for another user's read, continue and delete; the password stored only as a hash; and the HttpOnly session cookie.

UI scope: a sign-in screen and a sign-up screen (switching between them without a page reload), a signed-in header showing the user's email and a "Sign out" button, a busy indicator while the session is restored on load, inline field errors, announced form errors, password-manager-friendly autocomplete attributes (email, current-password, new-password), and the chat hidden until signed in.

Keep the "Clarifications" section. Write any new decision you made as a dated clarification bullet.
````

**Check:** `spec.md` still has FR IDs FR-001 to FR-024 and FR-028 to FR-031, and US6 now sits under "Out of scope (future)".

---

## Step 3: Plan (refresh)

Run `/clear`, then paste:

````text
/speckit-plan Feature folder: specs/002-user-auth. This REFRESHES the existing plan. BEFORE overwriting, read the current plan.md, research.md (decisions A-1 to A-19), data-model.md, quickstart.md and contracts/. Keep every research decision unchanged EXCEPT those listed below. Keep the decision IDs, so A-9 stays A-9 with new content. Also read the current code: ChatService, ChatController, ConversationRegistry, RateLimitFilter, GlobalExceptionHandler, SupportProperties, and frontend/src/hooks/useChat.ts and api/chatClient.ts. Feature 003 changed ChatService to write memory manually, so plan against the code as it is now. Use the spring-ai and java-springboot skills.

Changed decisions:
- A-2 dependencies (Spring Boot 4.1.1 manages all versions; never write a version for a managed artifact). These artifact names were verified in the Boot 4.1.1 BOM:
  main: spring-boot-starter-security, spring-boot-starter-jdbc, spring-boot-starter-flyway, org.flywaydb:flyway-database-postgresql, org.postgresql:postgresql (runtime), org.bouncycastle:bcprov-jdk18on (Argon2; this one is not Boot-managed, so pin a current version), spring-boot-docker-compose (optional, development only).
  test: spring-boot-starter-security-test, spring-boot-testcontainers, org.testcontainers:testcontainers-postgresql, org.testcontainers:testcontainers-junit-jupiter (Testcontainers 2.0.5 is managed by Boot 4.1.1).
  IMPORTANT Boot 4 detail: Flyway auto-configuration is in spring-boot-starter-flyway. Adding flyway-core alone does nothing in Boot 4.
- A-9 user store: PostgreSQL 17 through JdbcClient (no JPA). Development uses compose.yaml at the repository root, with service "postgres", image pgvector/pgvector:pg17, port 5432, a named volume, a healthcheck with pg_isready, and environment POSTGRES_DB=caramel, POSTGRES_USER and POSTGRES_PASSWORD read from .env. application.properties sets spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/caramel}, username ${DB_USERNAME:caramel}, password ${DB_PASSWORD:}. With spring-boot-docker-compose: spring.docker.compose.lifecycle-management=start-only, and the file is ../compose.yaml because the backend runs from backend/ (verify the property name with the skill script). Flyway migration V1__create_users.sql creates the users table from data-model.md (id uuid primary key, email varchar(254) not null, a unique index on lower(email), password_hash text not null, created_at timestamptz not null default now()). Remove every mention of H2.
- Tests (A-19): add one shared backend/src/test/java/ai/caramel/support/TestcontainersConfiguration.java (@TestConfiguration(proxyBeanMethods=false) with a @Bean @ServiceConnection PostgreSQLContainer using DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres")). With Testcontainers 2.x, check the package of PostgreSQLContainer with the verify script; it moved to org.testcontainers.postgresql. Every @SpringBootTest imports it. Reuse a single container for the whole test run. Existing tests that start the full context need this import, so list them.
- A-17 password reset: OUT OF SCOPE for this iteration. Delete the password-reset endpoints from the contract and the plan. Keep a short "future" note in research.md.

Kept decisions to restate briefly in plan.md (do not redesign them): A-1 server-side session; A-3 Argon2id via Spring Security's delegating PasswordEncoder; A-4 password policy plus common-password list; A-5 CSRF cookie readable by the SPA, header X-XSRF-TOKEN (use http.csrf(csrf -> csrf.spa()) if the resolved Spring Security 7 has it, which you check with the verify script; otherwise CookieCsrfTokenRepository.withHttpOnlyFalse() plus the documented SPA request handler); A-6 JSON AuthController (register, login, me) with an explicit SecurityContextRepository save and a session id change on login, and logout through the filter chain; A-7 to A-8 lifetimes and cookie flags (SESSION_COOKIE_SECURE=false documented for local HTTP); A-10 ownership in ConversationRegistry with 404 for foreign users and memory key userId + ":" + conversationId; A-11 to A-12 rate limits and the login throttle; A-13 errors through ApiError with codes UNAUTHENTICATED, INVALID_CREDENTIALS, EMAIL_UNAVAILABLE, WEAK_PASSWORD, INVALID_REQUEST and RATE_LIMITED, and a JSON 401 entry point (never a redirect, never an HTML login page); A-14 the controller reads the user id before the stream starts, and the chat package never imports Spring Security (enforce with a test); A-15 no generated default user; A-16 no passwords or session ids in logs, plus the verify-no-secrets extension that fails on localStorage or sessionStorage in frontend/src; A-18 frontend AuthProvider with screens and no router.

Package layout: ai.caramel.support.auth (SecurityConfig, AuthController, AuthService, UserRepository, PasswordPolicy, LoginThrottle, AuthenticatedUser, SessionAbsoluteTimeoutFilter); ai.caramel.support.chat stays free of security imports.

Frontend plan: src/auth/AuthProvider.tsx (status loading|signedOut|signedIn, user email), src/auth/authClient.ts (register, login, logout, me; credentials 'same-origin'; reads the XSRF-TOKEN cookie and sends X-XSRF-TOKEN on POST and DELETE), src/components/SignInForm.tsx, SignUpForm.tsx and AccountHeader.tsx. chatClient.ts sends the CSRF header too and turns a 401 into a SessionExpiredError. useChat keeps the unsent draft and the transcript on a 401 and shows the sign-in form as an overlay (FR-015).

Update quickstart.md: docker compose up -d, start the backend, start the frontend, and the manual checks for the 4 constitution tests. Update the contracts: contracts/auth-api.openapi.yaml (without reset) and contracts/chat-api-auth-changes.md.

Constitution check: fill the gate table. The "store recorded in the PRD before implementation" gate is satisfied by a FIRST task that edits 002-prd-user-auth.md section 13 and section 8. Make that the first task of the plan's implementation order.
````

**Check:** `research.md` A-9 says PostgreSQL with Flyway, there is no "H2" left (`grep -ri h2 specs/002-user-auth` returns nothing important), and the reset endpoints are gone from the contract.

---

## Step 4: Tasks (regenerate)

Run `/clear`, then paste:

````text
/speckit-tasks Feature folder: specs/002-user-auth. REPLACE the existing tasks.md entirely. The old list was never started. Generate it from the refreshed plan.md, spec.md, research.md, data-model.md and contracts/.

Rules (a small model will execute this list):
1. Phases: Phase 1 Setup: (a) update 002-prd-user-auth.md sections 8 and 13 with the decisions (gate task, first), (b) compose.yaml, (c) .env.example placeholders (DB_URL, DB_USERNAME, DB_PASSWORD, SESSION_COOKIE_SECURE), (d) pom.xml dependencies, (e) TestcontainersConfiguration and making the EXISTING tests green with it. Phase 2 Foundational: Flyway V1, UserRepository, PasswordEncoder, SecurityConfig with the JSON 401 entry point and CSRF, ApiError codes. Then one phase per user story in order (US1 sign up, US2 sign in and sign out, US3 session restore and expiry, US4 private conversations, US5 rate limits and throttle). The last phase is Polish: CLAUDE.md commands (docker compose, Docker needed for tests), quickstart run, log-leak test, the verify-no-secrets extension.
2. Format: "- [ ] T### [P?] [US#?] <imperative description> in <exact path>". End each task with "Verify: <exact command>".
3. Tests first for every behavior. The four constitution-required tests get their own tasks with these exact names: UnauthenticatedChatTest (401 on POST /api/chat and DELETE /api/chat/{id}), CrossUserConversationTest (404 for read, continue and delete), PasswordStorageTest (the stored value is an Argon2 hash and never the raw password), SessionCookieFlagsTest (HttpOnly, SameSite=Lax, Secure by default).
4. One file or one behavior per task, about 30 minutes or less.
5. Phase 1 must end with the existing 001 and 003 test suites passing against Testcontainers before any security code is added. Add this checkpoint: "Checkpoint: cd backend && mvn -q -B test (Docker running)".
6. Add a task that makes every existing controller test authenticate (with spring-security-test: .with(user(..)) or a real session, and .with(csrf())), and list those test classes by name.
7. Put this line at the top, verbatim: "Mark each task [X] immediately after its Verify command passes. Never mark a task without running its Verify command."
8. Add a checkpoint line at the end of each phase that runs the backend and frontend test suites.
````

**Check:** the first task edits `002-prd-user-auth.md`, the four required tests appear by name, and there are no password-reset tasks.

*Optional, still Haiku:* `/clear`, then `/speckit-analyze`.

---

## Step 5: Implement (one phase per session)

Start Docker first (`docker compose up -d` once `compose.yaml` exists). Run `/clear`, replace `<N>`, and paste. Repeat for each phase.

````text
/speckit-implement Feature folder: specs/002-user-auth. Execute ONLY Phase <N> of tasks.md, then stop.

Ground rules:
1. Before coding, read tasks.md, plan.md, research.md, data-model.md, contracts/, the constitution and CLAUDE.md. Load the spring-ai and java-springboot skills for backend tasks and frontend-design for UI tasks.
2. Do the tasks of Phase <N> in order. [P] tasks may be done in any order within the phase.
3. For each task: write or adjust the test first, run its Verify command and confirm it fails for the right reason, implement, then run Verify again. As soon as it passes, edit tasks.md and change that task's "- [ ]" to "- [X]", before starting the next task. Never mark a task done without a passing Verify.
4. Don't guess APIs. If a Spring Security, Spring Boot or Spring AI symbol or property does not resolve, check the real jar: bash .claude/skills/spring-ai/scripts/verify-spring-ai.sh class <fqcn> | props <prefix> | find <SimpleName>. Spring Security 7 and Boot 4 differ from older tutorials, so trust the jar over memory.
5. Security rules that are never negotiable: no password, session id, CSRF token or API key in logs, responses or test output; passwords only through the PasswordEncoder; unauthenticated requests get a JSON 401 (never a redirect); a foreign conversation is 404 (never 403); the chat package never imports org.springframework.security.
6. Schema changes only through new Flyway files. Never edit a migration that has already run. Never enable ddl-auto or schema auto-initialization.
7. Stay in scope: change only the files named by the current task, plus the tests it requires.
8. Stop rule: if the same Verify fails 3 times in a row, stop. Leave the task unchecked and report the command, the error output, and two hypotheses. Never delete, skip, @Disabled, or weaken a test to make it pass. If Docker is not running, stop and say so.
9. At the end of the phase, run the checkpoint: cd backend && mvn -q -B test, then cd frontend && npm test && npm run build && npm run verify:no-secrets. Fix regressions caused by this phase before reporting.
10. Final report: task IDs completed, test counts (passed/failed/skipped), anything deferred and why, and the next phase number.
````

After the last phase, run `/clear` and paste:

````text
/speckit-implement Feature folder: specs/002-user-auth. Do not start new tasks. Verify the feature is complete: (1) every task in tasks.md is [X]; list any that are not. (2) Run all backend and frontend checks from CLAUDE.md and report the counts. (3) Walk through quickstart.md: register, sign out, sign in, reload and stay signed in, a second user cannot open the first user's conversation id (404), 21 messages in a minute gives 429, and 6 wrong passwords trigger the throttle. Report each step as pass or fail. (4) Confirm that the constitution, 002-prd-user-auth.md, the contracts and CLAUDE.md match the code. Fix only documentation gaps. For code gaps, report them and leave them alone.
````

---

## Done when

- [ ] A visitor sees only the sign-in and sign-up screens. Anonymous chat is impossible, and the API returns a JSON 401.
- [ ] Sign up, sign out, sign in and reload all work, and the session survives a reload and ends on sign-out.
- [ ] Accounts survive a backend restart (they are in PostgreSQL). `docker compose down` without `-v` keeps them.
- [ ] A second user gets 404 for the first user's conversation id.
- [ ] Per-user chat limit, per-IP sign-in and sign-up limits, and the throttle after 5 failed sign-ins all work.
- [ ] `UnauthenticatedChatTest`, `CrossUserConversationTest`, `PasswordStorageTest` and `SessionCookieFlagsTest` pass.
- [ ] The thinking bubble from feature 003 still works for a signed-in user.
- [ ] `grep -rn "localStorage\|sessionStorage" frontend/src` finds nothing, and `verify:no-secrets` passes.
