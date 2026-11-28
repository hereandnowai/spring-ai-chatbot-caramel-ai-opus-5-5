# Implementation Plan: User Authentication for the Caramel AI Tech Support Chat

**Branch**: `002-user-auth` (spec directory only; the run harness manages git branches) | **Date**: 2026-11-21 | **Refreshed**: 2026-11-28 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/002-user-auth/spec.md` (refreshed 2026-11-28), built on `002-prd-user-auth.md` and constitution v2.2.0.

## Summary

Require sign-in before anyone can use the chat. A visitor registers or signs in with an email address and a password. The backend keeps the signed-in user in a server-side session carried by an `HttpOnly` cookie, and protects every `POST` and `DELETE` with a CSRF token. Each conversation is bound to the user who first used its identifier, and chat memory is keyed by user and conversation. The chat limit moves from per address to per user, and sign-in and sign-up get per-address and per-email limits. Accounts are stored in PostgreSQL 17 through `JdbcClient` and Flyway. Password reset is out of scope for this iteration.

### What this refresh changed

- **A-2**: new dependency set for PostgreSQL, Flyway, Docker Compose, and Testcontainers 2.x. No embedded database.
- **A-9**: PostgreSQL 17 everywhere, `compose.yaml`, and `V1__create_users.sql`.
- **A-17**: password reset is out of scope. Its endpoints, phase, mailer, and `SessionRegistry` are gone.
- **A-19**: one shared `TestcontainersConfiguration`.
- The plan now works against the code as it is after feature 003: `ChatService` reads and writes memory itself, and no memory advisor is used.
- Every other decision is kept. Their evidence was updated from the Spring Security 7.1.1 and Testcontainers 2.0.5 jars, which are now in the local cache. See the refresh log in [research.md](research.md).

## Kept decisions (restated; details in research.md)

| ID | Decision |
|----|----------|
| A-1 | Server-side servlet session in process memory, carried by an `HttpOnly` cookie. No JWT. |
| A-3 | Argon2id (`Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()`) as the only entry and default of an explicitly built `DelegatingPasswordEncoder`. The factory default would be bcrypt, so it is not used. |
| A-4 | NFKC normalization. 12 to 128 code points. Bundled common-password list (12 or more characters, case-insensitive). No composition rules. |
| A-5 | `http.csrf(csrf -> csrf.spa())`, which is **verified to exist** in Spring Security 7.1.1, plus a shared `CookieCsrfTokenRepository.withHttpOnlyFalse()` bean. The SPA handler does not load the token eagerly (verified), so a small `CsrfCookieFilter` keeps the `XSRF-TOKEN` cookie set. The header is `X-XSRF-TOKEN`. |
| A-6 | JSON `AuthController` with register, login, and me. On success it changes the session ID, rotates the CSRF token, saves the `SecurityContext` explicitly through `HttpSessionSecurityContextRepository`, and sets `signedInAt`. Logout goes through the filter chain and returns `204`. |
| A-7 | 8 h idle (`server.servlet.session.timeout`). 7 d absolute (`SessionAbsoluteTimeoutFilter`, injected `Clock`). Both configurable. |
| A-8 | `HttpOnly`, `SameSite=Lax`, and `Secure=${SESSION_COOKIE_SECURE:true}`. `SESSION_COOKIE_SECURE=false` is documented for local HTTP only. |
| A-10 | `ConversationRegistry` entries carry `ownerUserId`, bound atomically on first use. A foreign user gets `404 CONVERSATION_NOT_FOUND`, and an unknown-id `DELETE` gets the same. The memory key is `userId + ":" + conversationId`. |
| A-11 | `SlidingWindowLimiter` extracted. Chat: 20 per minute per user ID. Auth: sign-in 10 per minute per address, sign-up 5 per hour per address and 5 per hour per email (FR-022). |
| A-12 | `LoginThrottle`: after 5 failures in 15 minutes, a 30 s delay doubling up to 15 minutes, tracked per email whether registered or not. |
| A-13 | Errors go through `ApiError`. Auth codes: `UNAUTHENTICATED`, `INVALID_CREDENTIALS`, `EMAIL_UNAVAILABLE`, `WEAK_PASSWORD`, `INVALID_REQUEST`, and `RATE_LIMITED`. `CSRF_INVALID`, `SERVICE_UNAVAILABLE`, and `CONVERSATION_NOT_FOUND` support A-5, the database-down edge case, and A-10. JSON `401` entry point, with no redirect, no HTML login page, and no `WWW-Authenticate`. A CSRF failure on a protected path without a session returns `401`, not `403`. |
| A-14 | The controller reads the user ID from `java.security.Principal` before the stream starts. Async and error dispatches are permitted. The `chat` package never imports Spring Security, which a test enforces. |
| A-15 | Our own `UserDetailsService` and `AuthenticationManager` beans, so no generated default user is created. A log test checks this. |
| A-16 | No password, session ID, or CSRF token in logs. `verify-no-secrets` also fails on `localStorage` or `sessionStorage` in `frontend/src/`. |
| A-18 | `AuthProvider` and screens. No router. The chat stays mounted, with a sign-in overlay, when the session expires. |

## Technical Context

**Language/Version**: Java 21 (installed: OpenJDK 21.0.13); TypeScript 5.x on Node 22 (installed: v22.22.2).

**Primary Dependencies**:

- Backend, existing: Spring Boot 4.1.1, Spring AI 2.0.1 (`spring-ai-starter-model-google-genai`), `spring-boot-starter-webmvc`, `spring-boot-starter-validation`.
- Backend, new (research A-2, no versions on Boot-managed artifacts):
  - `spring-boot-starter-security` (Spring Security 7.1.1)
  - `spring-boot-starter-jdbc`
  - `spring-boot-starter-flyway` and `org.flywaydb:flyway-database-postgresql` (Flyway 12.4.0)
  - `org.postgresql:postgresql` (runtime, 42.7.13)
  - `org.bouncycastle:bcprov-jdk18on` **1.87**, pinned in a property
  - `spring-boot-docker-compose` (optional)
- Backend tests, new: `spring-boot-starter-security-test`, `spring-boot-testcontainers`, `org.testcontainers:testcontainers-postgresql`, and `org.testcontainers:testcontainers-junit-jupiter` (Testcontainers 2.0.5).
- Frontend: no new dependencies (React 19, Vite, Vitest, React Testing Library, `react-markdown`, `remark-gfm`).

**Storage**:

- Accounts: PostgreSQL 17 (`pgvector/pgvector:pg17`). The schema is managed only by Flyway (`db/migration/V1__create_users.sql`).
- Process memory only (Constitution V, FR-038): sessions, CSRF state, conversation ownership, chat memory, throttle state, and rate-limit windows.

**Testing**:

- Backend: JUnit 5, Spring Boot Test, MockMvc with `spring-security-test`, Reactor `StepVerifier`, and Testcontainers through one shared `TestcontainersConfiguration` (research A-19).
- Frontend: Vitest and React Testing Library.
- The four constitution tests are listed in [quickstart.md](quickstart.md) step 4.

**Target Platform**: Linux or macOS server (JVM) plus a static browser bundle. Development needs a Docker engine.

**Project Type**: Web application (`backend/` and `frontend/`).

**Performance Goals**:

- Sign-in within about 1 s, including hashing (SC-004).
- First visible output (thinking or answer) within 2 s, unchanged (SC-005).
- Session check on load within 1 s (SC-013).
- One Argon2 hash about 250 ms or less (to be measured, quickstart step 9).

**Constraints**:

- No password, session ID, or CSRF token in logs, in response bodies, or in the frontend bundle (FR-005, FR-013, FR-024).
- No credential in `localStorage` or `sessionStorage` (Constitution VI).
- `ChatService` receives only a `String userId`, and the `chat` package imports nothing from Spring Security (Constitution V).
- Auth never calls the model provider (FR-028).
- SSE events are unchanged (FR-037, SC-012).
- `DB_PASSWORD` is a secret read from `.env` (Constitution II).

**Scale/Scope**: MVP, single instance. Sessions, throttles, limiters, and ownership are per instance. Several instances would need a shared session store and shared limiters, which is out of scope.

**Environment note**: The Docker daemon was not running on this machine on 2026-11-28. It must run before any backend test that starts the Spring context, and before the backend starts. No item in this plan is marked NEEDS CLARIFICATION.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-checked after Phase 1 design.*

| # | Principle / rule (constitution v2.2.0) | Pre-research | Post-design | How the plan satisfies it |
|---|----------------------------------------|--------------|-------------|---------------------------|
| I | Scope Discipline | PASS | PASS | Builds only sign-up, sign-in, sign-out, session persistence, and per-user access control. Password reset is out of scope (A-17, FR-036). No social login, MFA, roles, admin UI, profile screens, email verification, or CAPTCHA. |
| II | Secrets stay in the backend | PASS | PASS | `DB_PASSWORD` comes from `.env`, with a placeholder in `.env.example`, and `compose.yaml` reads it from the same file. There is no session signing key (server-side sessions) and no SMTP credential. `AuthLogLeakTest` and the generated-password check (A-15, A-16). `verify-no-secrets` is extended. |
| III | Grounded persona | PASS | PASS | System prompt, persona, guardrails, and thinking behavior are untouched. Nothing about the user is sent to the model. |
| IV | Resilient streamed calls | PASS | PASS | Auth never calls the provider (`AuthWithoutProviderTest`, SC-007). The expired-session draft is kept (A-18). A stream that started while signed in finishes (A-14, quickstart step 8). `thinking` and `token` stay separate, and memory still holds only the message and the answer. |
| V | Layered, configuration-driven design | PASS | PASS | New `auth` package (controller, service, repository, security config). `chat` receives a `String userId` and has no security import (`ChatLayerHasNoSecurityImportsTest`). Memory stays in process, keyed by user and conversation. Ownership is not persisted. The model name is unchanged. Contract changes are documented in [contracts/](contracts/) and recorded in the PRD by step 0. |
| VI | Authenticated access and account security | PASS | PASS | Both chat endpoints require a session (`401`), including when the CSRF header is also missing (A-13). Argon2id only. 12 to 128 characters with a common-password list and no composition rules. Server-side session with an `HttpOnly`, `Secure`, `SameSite=Lax` cookie and no JWT. 8 h idle and 7 d absolute, both configurable. CSRF on `POST` and `DELETE` (`403`). One sign-in failure message. Per-address and per-email limits with an increasing delay. Sign-up 5 per hour per address (the baseline). Per-user chat limit. Foreign conversations return `404`. PostgreSQL 17. All four required tests are planned. |
| Tech | Backend Java, Spring Boot, Spring AI, Spring Security; React and TypeScript SPA; model unchanged | PASS | PASS | No other stack is introduced. |
| Tech | PostgreSQL 17 everywhere; `compose.yaml` with `pgvector/pgvector:pg17`; Testcontainers with the same image; no embedded database | PASS | PASS | A-9 and A-19. No embedded database appears in any artifact of this feature. |
| Tech | Schema only through Flyway in `db/migration`; DDL generation and library schema initialization off | PASS | PASS | `V1__create_users.sql`. `spring.sql.init.mode=never`. No JPA. Spring AI JDBC memory is not used. |
| Tech | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` from `.env`, with placeholders | PASS | PASS | `application.properties` uses `${DB_URL:...}`, `${DB_USERNAME:caramel}`, and `${DB_PASSWORD:}`, and `.env.example` gets the placeholders (step 1). |
| Tech | Store recorded in `002-prd-user-auth.md` before implementation | **OPEN** (satisfied by step 0) | **OPEN** (satisfied by step 0) | **Step 0**, the first task of the implementation order, edits PRD **section 13** (answers for user store, session mechanism, session lifetime, password reset deferred, email verification not in this iteration) and **section 8** (user store: PostgreSQL 17 through `JdbcClient` and Flyway, Docker Compose locally, Testcontainers in tests). It also updates section 9 (remove the password-reset rows, add the chat contract changes) and section 5 (reset marked future), as Constitution V requires for contract changes. No code task starts before step 0. This plan does not edit the PRD. |
| Workflow | Auth changes include the required tests | PASS | PASS | `ChatEndpointsAuthTest`, `ConversationOwnershipTest`, `PasswordHashStorageTest`, and `SessionCookieTest`, plus the tests in A-19. |
| Workflow | Rate limiting and abuse protection before public deployment | PASS | PASS (baseline) | Per-user chat limits, per-address and per-email auth limits, the sign-in throttle, and sign-up 5 per hour per address (the recorded baseline). Email verification and CAPTCHA are to be revisited before any public deployment with open registration. That is a known later decision, not a violation. |
| Workflow | Backend tests need Docker; `CLAUDE.md` says so and lists the compose commands | OPEN | OPEN (planned, step 9) | The last step updates `CLAUDE.md`: Docker requirement, `docker compose up -d`, `docker compose down`, `docker compose logs -f postgres`, PostgreSQL 17, Flyway, the `DB_*` settings, and the new test classes. |
| Workflow | `.env.example` has a placeholder for every secret; `.gitignore` excludes `.env` | PASS | PASS | `.gitignore` already excludes `.env` and `.env.*` except `.env.example`. Step 1 adds `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and `SESSION_COOKIE_SECURE`. No new ignore entry is needed, because no database file lives in the repository. |

**Gate result**: PASS. There are no violations. Two items are open work with an assigned step: recording the store in the PRD (step 0, first) and the `CLAUDE.md` update (step 9).

### Additions beyond the PRD (justified, not violations)

| Addition | Why needed | Simpler alternative rejected because |
|----------|-----------|--------------------------------------|
| `SessionAbsoluteTimeoutFilter` | The container tracks idle time only. FR-011 needs a 7-day maximum. | A longer idle limit alone lets an active session live forever. |
| `CsrfCookieFilter` | `csrf.spa()` defers the token, so a visitor would otherwise get no `XSRF-TOKEN` cookie (verified, A-5). | Reading the token in each controller misses the first `GET` and the `401` path. |
| `SlidingWindowLimiter` extracted from `RateLimitFilter` | Chat, sign-in, and sign-up limits need the same logic. | Three copies triple the code to test. |
| Common-password list file | FR-004 needs a list. An external service adds privacy and availability risk (A-4). | A short list in code is too small to be useful. |
| `bcprov` dependency | Argon2 in Spring Security needs it (A-3). | bcrypt would need a pre-hash to honor the 128-character maximum. |
| `DELETE` of an unknown identifier returns `404` | So "unknown" cannot be told apart from "someone else's" (A-10). | Keeping `204` lets a user probe which identifiers exist. |
| Shared static Testcontainers container | Several test contexts would otherwise start several databases (A-19). | Per-context containers slow the suite and multiply Docker load on a shared machine. |

## Project Structure

### Documentation (this feature)

```text
specs/002-user-auth/
├── plan.md                           # This file (/speckit-plan output)
├── research.md                       # Phase 0 output (A-1 to A-19, refresh log)
├── data-model.md                     # Phase 1 output
├── quickstart.md                     # Phase 1 output
├── contracts/
│   ├── auth-api.openapi.yaml         # Auth endpoints (no password reset)
│   └── chat-api-auth-changes.md      # Changes to the 001/003 chat contract
├── checklists/
│   └── requirements.md               # From /speckit-specify
├── spec.md
└── tasks.md                          # Phase 2 output (/speckit-tasks; must be regenerated from this plan)
```

### Source Code (repository root)

New files are marked `+`. Existing files that change are marked `~`.

```text
compose.yaml                                                   + postgres service, pgvector/pgvector:pg17, 5432, named volume, pg_isready healthcheck
.env.example                                                   ~ DB_URL, DB_USERNAME, DB_PASSWORD, SESSION_COOKIE_SECURE placeholders
002-prd-user-auth.md                                           ~ step 0: sections 13 and 8 (store), 9 (contract), 5 (reset future)
CLAUDE.md                                                      ~ step 9: Docker requirement, compose commands, DB settings, new tests

backend/
├── pom.xml                                                    ~ dependencies from research A-2, <bouncycastle.version>1.87</bouncycastle.version>
├── src/main/java/ai/caramel/support/
│   ├── auth/                                                  + authentication layer (Constitution V)
│   │   ├── SecurityConfig.java                                + filter chain: csrf.spa() + shared repo, CsrfCookieFilter,
│   │   │                                                        SessionAbsoluteTimeoutFilter, permit register/login and ASYNC/ERROR
│   │   │                                                        dispatch, logout 204, form login/basic off, JSON 401/403,
│   │   │                                                        PasswordEncoder, AuthenticationManager, UserDetailsService
│   │   ├── AuthController.java                                + register, login, me (session id change, CSRF rotation, context save)
│   │   ├── AuthService.java                                   + sign-up rules, per-email sign-up limit, throttle, DB-down mapping
│   │   ├── UserRepository.java                                + JdbcClient: insert, find by lower(email)
│   │   ├── PasswordPolicy.java                                + NFKC, 12..128 code points, common list
│   │   ├── LoginThrottle.java                                 + per-email failures and capped doubling delay
│   │   ├── AuthenticatedUser.java                             + record(id, email); getName() is the id
│   │   ├── SessionAbsoluteTimeoutFilter.java                  + 7-day limit from signedInAt
│   │   ├── CsrfCookieFilter.java                              + loads the deferred CSRF token
│   │   ├── JsonAuthenticationEntryPoint.java                  + 401 UNAUTHENTICATED, no WWW-Authenticate
│   │   ├── JsonAccessDeniedHandler.java                       + 403 CSRF_INVALID; 401 for a protected path without a session
│   │   ├── AuthRateLimitFilter.java                           + per-address limits on login and register
│   │   ├── AuthErrorCode.java                                 + codes from research A-13
│   │   ├── AuthExceptionHandler.java                          + advice for AuthController only
│   │   ├── AuthProperties.java                                + support.auth.* (absolute timeout, limits, throttle)
│   │   └── RegisterRequest.java, LoginRequest.java, MeResponse.java   + request and response records
│   ├── chat/                                                  (no org.springframework.security import, enforced by a test)
│   │   ├── ChatService.java                                   ~ stream(userId, conversationId, message), clear(userId, conversationId),
│   │   │                                                        memory key userId + ":" + conversationId for get, add, clear
│   │   ├── ConversationRegistry.java                          ~ Entry.ownerUserId; tryBeginTurn(userId, id) checks owner before busy;
│   │   │                                                        remove(userId, id) returns whether it was owned; idleBefore returns owner and id
│   │   ├── ConversationNotFoundException.java                 + mapped to 404
│   │   ├── ConversationExpiryTask.java                        ~ clears by owner and id
│   │   └── ChatErrorCode.java                                 ~ CONVERSATION_NOT_FOUND
│   ├── config/
│   │   └── SupportProperties.java                             ~ RateLimit javadoc: per user; trustForwardedFor now used by auth limiter only
│   └── web/
│       ├── ChatController.java                                ~ Principal argument, userId read before the stream; DELETE unknown or foreign is 404
│       ├── RateLimitFilter.java                               ~ keys by request.getUserPrincipal().getName(), uses SlidingWindowLimiter
│       ├── SlidingWindowLimiter.java                          + extracted from RateLimitFilter
│       ├── ApiError.java                                      ~ code as String, optional fieldErrors (omitted when empty)
│       └── GlobalExceptionHandler.java                        ~ scoped to ChatController; 404 mapping; re-throws security exceptions
├── src/main/resources/
│   ├── application.properties                                 ~ datasource, hikari timeout, flyway, sql.init off, docker compose,
│   │                                                            session timeout and cookie flags, support.auth.*, security log level
│   ├── db/migration/V1__create_users.sql                      + users table and unique index on lower(email)
│   └── auth/common-passwords.txt                              + list of 12+ character common passwords, source and licence in header
└── src/test/java/ai/caramel/support/
    ├── TestcontainersConfiguration.java                       + shared static PostgreSQLContainer (org.testcontainers.postgresql),
    │                                                            @Bean(destroyMethod = "") @ServiceConnection
    ├── AuthTestSupport.java                                   + signed-in request post-processor plus csrf()
    ├── auth/                                                  + PasswordHashStorageTest, SessionCookieTest, CsrfTest, AuthControllerTest,
    │                                                            PasswordEncoderTest, PasswordPolicyTest, LoginThrottleTest, SessionExpiryTest,
    │                                                            AuthRateLimitFilterTest, AuthLogLeakTest, FlywayMigrationTest, AuthWithoutProviderTest
    ├── chat/                                                  + ConversationOwnershipTest, ChatLayerHasNoSecurityImportsTest
    │                                                          ~ ChatServiceStreamTest, ChatServiceFailureTest, ChatServiceThinkingTest,
    │                                                            ConversationIsolationTest, MemoryWindowTest, ConversationRegistryCommitTest,
    │                                                            ConversationExpiryTest
    ├── web/                                                   + ChatEndpointsAuthTest
    │                                                          ~ ChatControllerStreamTest, ClearConversationTest, ConversationBusyTest,
    │                                                            RateLimitFilterTest, StreamingFlushTest, ApiKeyLeakTest
    └── live/                                                  ~ ProviderSmokeIT, ThinkingSmokeIT, GuardrailEvalIT (import, userId argument)

frontend/
├── scripts/verify-no-secrets.mjs                              ~ also scans src/ for localStorage and sessionStorage
├── src/
│   ├── auth/
│   │   ├── AuthProvider.tsx                                   + status loading|signedOut|signedIn, user { id, email }, sessionExpired,
│   │   │                                                        signIn, signUp, signOut, markSessionExpired; useAuth hook
│   │   └── authClient.ts                                      + register, login, logout, me; credentials 'same-origin';
│   │                                                            xsrfHeaders() reads the XSRF-TOKEN cookie; one CSRF refresh-and-retry
│   ├── components/
│   │   ├── SignInForm.tsx                                     + labeled fields, autocomplete, field and form errors, retry time,
│   │   │                                                        plain "Contact support to reset your password" text; also used as overlay
│   │   ├── SignUpForm.tsx                                     + same, new-password; switch keeps email, clears password and errors
│   │   ├── AccountHeader.tsx                                  + email and "Sign out" beside "New chat"
│   │   ├── SessionCheck.tsx                                   + "Checking your session…" and the "Try again" error (FR-034)
│   │   ├── Composer.tsx                                       ~ controlled: value and onChange from useChat
│   │   └── ChatWindow.tsx                                     ~ AccountHeader, sign-in overlay when sessionExpired
│   ├── api/
│   │   ├── chatClient.ts                                      ~ X-XSRF-TOKEN on POST and DELETE, credentials 'same-origin',
│   │   │                                                        401 → SessionExpiredError, 404 → ChatApiError(CONVERSATION_NOT_FOUND)
│   │   └── errorMessages.ts                                   ~ UNAUTHENTICATED, CSRF_INVALID, CONVERSATION_NOT_FOUND
│   ├── hooks/useChat.ts                                       ~ owns draft; on SessionExpiredError keeps transcript, drops the refused turn,
│   │                                                            restores its text to draft, calls onSessionExpired; resets on user change
│   ├── types/chat.ts                                          ~ three new error codes
│   └── App.tsx                                                ~ AuthProvider; SessionCheck, SignIn/SignUp, or ChatWindow
└── tests/                                                     + auth/authClient, auth/AuthProvider, components/SignInForm, SignUpForm,
                                                                 AccountHeader, SessionCheck, hooks/useChat.auth (401 keeps draft, user switch)
                                                               ~ existing useChat and chatClient tests: CSRF header, credentials
```

**Structure Decision**: The existing web-application layout (`backend/`, `frontend/`) is kept. Authentication is a new `ai.caramel.support.auth` package beside `chat`, `config`, and `web`, so Constitution V's layer separation holds. `chat` receives a `String userId` and does not know how it was obtained.

## Code-level design notes (against the code after feature 003)

These pin down how the existing classes change, so `/speckit-tasks` and `/speckit-implement` do not have to rediscover them.

1. **`ChatService.stream(userId, conversationId, message)`**:
   - It calls `conversations.tryBeginTurn(userId, conversationId)`, which throws `ConversationNotFoundException` for a foreign owner and returns `false` when busy. Both happen synchronously, before the `Flux` is returned, the same way `ConversationBusyException` works today.
   - It computes `String memoryKey = userId + ":" + conversationId` once. `chatMemory.get(memoryKey)` and `chatMemory.add(memoryKey, ...)` replace the `conversationId` arguments. `commitTurn`, `attachTurn`, and `endTurn` keep using `conversationId`, because the registry is keyed by it.
   - Thinking routing, deadlines, and the write-after-completion rule are unchanged.
2. **`ChatService.clear(userId, conversationId)`**: it calls `conversations.remove(userId, conversationId)`. If the result is `false`, meaning unknown or foreign, it throws `ConversationNotFoundException` and touches no memory. Otherwise it calls `chatMemory.clear(memoryKey)`. The cancel-then-clear ordering from research R-6 (001) is kept.
3. **`ConversationRegistry`**:
   - `Entry` gains a `final String ownerUserId`. `computeIfAbsent(conversationId, id -> new Entry(userId, now))` makes the first binding atomic, and the owner check follows it.
   - `idleBefore` returns `List<IdleConversation(ownerUserId, conversationId)>`.
   - `isTracked` stays for tests.
4. **`ConversationExpiryTask`**: it calls `chatService.clear(idle.ownerUserId(), idle.conversationId())`. Because the task is the owner, the call never throws.
5. **`ChatController`**:
   - `chat(Principal principal, @Valid @RequestBody ChatRequest request)` reads `principal.getName()` first, and the existing `switchOnFirst` pre-stream mapping is unchanged.
   - `clear(Principal principal, @PathVariable ...)` returns `204` or lets `ConversationNotFoundException` map to `404`.
   - `ChatController` imports only `java.security.Principal`.
6. **`RateLimitFilter`**: `shouldNotFilter` is unchanged. The key is `request.getUserPrincipal()`. If the principal is `null`, which cannot happen after the security chain, the filter passes the request through, and security has already answered `401`. The window logic moves to `SlidingWindowLimiter(limit, window, clock)` with `admit(key) -> retryAfterSeconds`, and `AuthRateLimitFilter` reuses it.
7. **`GlobalExceptionHandler`**:
   - `@RestControllerAdvice(assignableTypes = ChatController.class)`.
   - `ConversationNotFoundException` maps to `404 CONVERSATION_NOT_FOUND`.
   - A handler for `AuthenticationException` and `AccessDeniedException` re-throws them.
   - `statusFor` gains the new code.
8. **`ApiError`**: `record ApiError(String code, String message, Integer retryAfterSeconds, @JsonInclude(NON_EMPTY) List<FieldError> fieldErrors)`, with factories `of(ChatErrorCode)`, `from(ChatFailure)`, and `of(AuthErrorCode, ...)`. The existing chat JSON stays byte-for-byte the same, and the SSE `error` payload test protects this.
9. **`SupportProperties`**: no new fields. Auth settings go in `AuthProperties` (`support.auth`), picked up by the existing `@ConfigurationPropertiesScan`. `TestSettings` is unchanged.
10. **Security filter order**: `SessionAbsoluteTimeoutFilter` runs before `SecurityContextHolderFilter`, `CsrfCookieFilter` after `CsrfFilter`, and `AuthRateLimitFilter` before `CsrfFilter`, so floods are limited cheaply. The chain bean depends only on the entry point, the handlers, the filters, and the CSRF repository, so `@WebMvcTest` can `@Import(SecurityConfig.class)` with the user-service beans mocked.
11. **`application.properties` additions**:
    - datasource (`DB_*`) and `spring.datasource.hikari.connection-timeout=5s`
    - `spring.sql.init.mode=never`
    - `spring.docker.compose.file=../compose.yaml` and `spring.docker.compose.lifecycle-management=start-only`
    - `server.servlet.session.timeout=${SESSION_IDLE_TIMEOUT:8h}`
    - the session cookie flags (A-8)
    - `support.auth.session.absolute-timeout=7d` and the `support.auth.rate-limit.*` and `support.auth.throttle.*` defaults
    - `logging.level.org.springframework.security=WARN`
12. **Frontend `useChat`**:
    - It takes `{ userId, onSessionExpired }`.
    - When `send` or `retry` gets `SessionExpiredError`, it removes the user and assistant messages that `send` just added (the server refused them before streaming), puts the text back in `draft`, and calls `onSessionExpired`. A `retry` that gets a `401` leaves the reply as failed, so it can be retried after sign-in.
    - A change of `userId` clears the transcript and the conversation ID and keeps `draft`.
    - Before sign-out, `AuthProvider` asks the chat to run a best-effort `DELETE`.

## Implementation Order (input to `/speckit-tasks`)

Each step ends with its tests passing. Steps 0 and 1 block everything else.

| Step | Content | Stories | Notes |
|------|---------|---------|-------|
| **0. PRD record (first task)** | Edit `002-prd-user-auth.md` **section 13**: answer user store (PostgreSQL 17 everywhere, Docker Compose locally, Testcontainers in tests), session mechanism (server-side session cookie, no JWT), session lifetime (8 h and 7 d), password reset (deferred), and email verification (not in this iteration; revisit with CAPTCHA before public open registration). Edit **section 8**: user store is PostgreSQL 17 through `JdbcClient` with Flyway migrations. Also update section 9 (remove the reset rows, add the chat changes from [contracts/chat-api-auth-changes.md](contracts/chat-api-auth-changes.md)) and section 5 (reset marked future). | | Satisfies the "store recorded in the PRD before implementation" gate and the Constitution V contract rule. No code before this. |
| 1. Infrastructure | `compose.yaml`, `.env.example`, `pom.xml` dependencies, `application.properties` datasource, Flyway, and compose settings, `V1__create_users.sql`, `TestcontainersConfiguration`, and the import on every `@SpringBootTest` (A-19 list). Run `docker compose up -d`, then quickstart steps 1 to 3. | | Existing tests must pass again with the database in place before any security is added. |
| 2. Security foundation | `SecurityConfig`, `PasswordEncoder`, JSON entry point and access-denied handler, `CsrfCookieFilter`, session settings, `AuthTestSupport`. Existing chat tests are updated to sign in and send CSRF. `ChatEndpointsAuthTest`, `CsrfTest`, `PasswordEncoderTest`. | US4 (401) | |
| 3. Sign-up, sign-in, sign-out, persistence | `UserRepository`, `PasswordPolicy`, `AuthService`, `AuthController`, logout, `SessionAbsoluteTimeoutFilter`. `PasswordHashStorageTest`, `SessionCookieTest`, `AuthControllerTest`, `SessionExpiryTest`, `FlywayMigrationTest`, `AuthWithoutProviderTest`. Frontend: `authClient`, `AuthProvider`, `SessionCheck`, `SignInForm`, `SignUpForm`, `AccountHeader`, `App`. | US1, US2, US3 (restore) | MVP slice. |
| 4. Ownership | Registry owner, `ConversationNotFoundException`, composite memory key, `clear` and `DELETE` `404`, expiry by owner, `ChatController` `Principal`. `ConversationOwnershipTest`, `ChatLayerHasNoSecurityImportsTest`. Frontend `404` message. | US4 | |
| 5. Expired session UX | `chatClient` `SessionExpiredError` and CSRF header, controlled `Composer`, `useChat` draft handling, sign-in overlay, user switch. `StreamingFlushTest` extension (A-14). | US3 | |
| 6. Limits | `SlidingWindowLimiter`, per-user `RateLimitFilter`, `AuthRateLimitFilter`, per-email sign-up limit, `LoginThrottle`, frontend retry time. | US5 | |
| 7. Hardening | `AuthLogLeakTest`, the `verify-no-secrets` extension, accessibility pass (FR-029, FR-035, FR-039), the SSE-unchanged assertion (SC-012), quickstart steps 8 to 15. | all | |
| 8. Live checks | `ProviderSmokeIT`, `ThinkingSmokeIT`, and `GuardrailEvalIT` with the Testcontainers import and the `userId` argument, run with the key. | | Confirms the persona and thinking are unaffected. |
| 9. Docs | `CLAUDE.md`: Docker requirement for backend tests, `docker compose up -d`, `docker compose down`, `docker compose logs -f postgres`, PostgreSQL 17, Flyway, `DB_*`, `SESSION_COOKIE_SECURE`, and the new test classes. | | Constitution workflow gate. |

## Decisions the user still owns

None of these block this plan:

1. **Bot sign-up mitigation beyond the baseline** (email verification or CAPTCHA), before any public deployment with open registration.
2. **Production PostgreSQL hosting.** The engine is fixed at PostgreSQL 17; who runs it in production is not.
3. **Password reset**, as a later feature, which needs an SMTP provider (research A-17).

## Complexity Tracking

No constitution violations to justify. Each addition in the table above is tied to a spec requirement, a constitution rule, or a verified library behavior.
