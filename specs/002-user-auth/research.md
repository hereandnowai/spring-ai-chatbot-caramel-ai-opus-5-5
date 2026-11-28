# Research: User Authentication for the Caramel AI Tech Support Chat

**Feature**: [spec.md](spec.md) | **Plan**: [plan.md](plan.md) | **Date**: 2026-11-21 | **Refreshed**: 2026-11-28

Entries use the format Decision, Rationale, Alternatives, Evidence. Evidence labels:

- **Verified**: checked against the repository, the local Maven cache (`javap` and the Spring Boot configuration metadata, through `.claude/skills/spring-ai/scripts/verify-spring-ai.sh`), or the installed toolchain.
- **Unverified**: depends on a running app, a browser, or a running Docker engine. Each has a gate in [quickstart.md](quickstart.md).

IDs use an `A-` prefix so they do not collide with the `R-` entries in `specs/001-tech-support-chat/research.md` and `specs/003-thinking-answer-bubbles/research.md`.

## Refresh log (2026-11-28)

| ID | Change |
|----|--------|
| A-2 | **Changed.** Dependency list replaced. PostgreSQL, Flyway (through `spring-boot-starter-flyway`), Docker Compose support, and Testcontainers 2.x. No embedded database, no mail starter. |
| A-9 | **Changed.** PostgreSQL 17 in every environment, `compose.yaml` for development, Flyway migration `V1__create_users.sql`. The embedded development database is gone. |
| A-17 | **Changed.** Password reset is out of scope for this iteration. A short future note replaces the design. |
| A-19 | **Changed.** One shared `TestcontainersConfiguration`, one container for the whole test run, and an updated list of affected tests based on the code as it is after feature 003. |
| A-5, A-6, A-11, A-13, A-14, A-15, A-16 | **Unchanged in substance.** Evidence updated from the jars now in the local cache. References to password-reset paths removed. A-11 gains the per-email sign-up limit that the refreshed spec (FR-022) requires. A-13 lists the error codes named in the refresh. A-14 records how the async-dispatch gate is closed. |
| A-1, A-3, A-4, A-7, A-8, A-10, A-12, A-18 | Unchanged, except wording that referred to the old embedded database, reset tokens, or the code before feature 003. |

## A-1. Session mechanism

- **Decision**: Server-side session in the servlet container, carried by an `HttpOnly` cookie. The session lives in process memory.
- **Rationale**: Constitution VI requires a server-side servlet session carried by a cookie, and sign-out must end the session on the server (FR-012). A server-side session can be invalidated at once. It needs no signing key, so there is no new signing secret to protect. Losing sessions on restart is accepted (spec Edge Cases, FR-038) because accounts survive.
- **Alternatives**:
  - Stateless JWT in a cookie. Rejected: the constitution forbids it, and it cannot be revoked on sign-out without a deny-list, which is server-side state anyway.
  - Spring Session with a database. Rejected: FR-038 forbids writing sessions to a durable store in this feature, and horizontal scale-out is out of scope.
- **Evidence**: Constitution v2.2.0 Principle VI. **Verified** against the documents.

## A-2. Dependencies (changed)

- **Decision**: Spring Boot 4.1.1 manages every version below except `bcprov`. No `<version>` is written for a Boot-managed artifact.

  | Scope | Artifact | Why |
  |-------|----------|-----|
  | main | `org.springframework.boot:spring-boot-starter-security` | Filter chain, CSRF, sessions, logout. Pulls Spring Security 7.1.1. |
  | main | `org.springframework.boot:spring-boot-starter-jdbc` | `JdbcClient`, HikariCP. |
  | main | `org.springframework.boot:spring-boot-starter-flyway` | Flyway auto-configuration. In Boot 4 it lives in `spring-boot-flyway`, pulled by this starter. Adding `flyway-core` alone does nothing. |
  | main | `org.flywaydb:flyway-database-postgresql` | Flyway's PostgreSQL support. Flyway 10 and later ship database support as separate modules. |
  | runtime | `org.postgresql:postgresql` | JDBC driver. |
  | main | `org.bouncycastle:bcprov-jdk18on`, version **1.87** pinned in a `<bouncycastle.version>` property | Needed by `Argon2PasswordEncoder` (A-3). Not managed by Boot. |
  | main, `<optional>true</optional>` | `org.springframework.boot:spring-boot-docker-compose` | Starts `compose.yaml` when the backend starts in development (A-9). Optional, so it does not leak to other modules. |
  | test | `org.springframework.boot:spring-boot-starter-security-test` | `spring-security-test` request post-processors for MockMvc. |
  | test | `org.springframework.boot:spring-boot-testcontainers` | `@ServiceConnection`. |
  | test | `org.testcontainers:testcontainers-postgresql` | `PostgreSQLContainer`. |
  | test | `org.testcontainers:testcontainers-junit-jupiter` | JUnit 5 integration. |

- **Rationale**: Boot manages Security 7.1.1, Flyway 12.4.0, the PostgreSQL driver 42.7.13, and Testcontainers 2.0.5, so they stay in step with Boot upgrades. `bcprov` is the one unmanaged library, so it is pinned. 1.87 is the latest release on Maven Central (checked on 2026-11-28).
- **Not added**: `spring-boot-starter-mail` (A-17), any JPA or Hibernate artifact (A-9), any embedded database.
- **Evidence** (all **Verified** on 2026-11-28):
  - `spring-boot-dependencies-4.1.1.pom` manages `spring-security.version` 7.1.1, `flyway.version` 12.4.0, `postgresql.version` 42.7.13, and `testcontainers.version` 2.0.5. It lists `spring-boot-starter-security`, `spring-boot-starter-security-test`, `spring-boot-starter-flyway`, `spring-boot-starter-jdbc`, `spring-boot-testcontainers`, and `spring-boot-docker-compose`.
  - Spring Security 7.1.1 config, web, core, and crypto jars were downloaded to the local cache to check the APIs used in A-3, A-5, and A-15.
  - `flyway-core` and `flyway-database-postgresql` 12.4.0, `testcontainers-postgresql` 2.0.5, and `spring-boot-testcontainers` 4.1.1 are in the local cache.
  - `bcprov-jdk18on` 1.87 is not yet cached. The first build downloads it.

## A-3. Password hashing

- **Decision**: Argon2id through `Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()`, as the default of a `DelegatingPasswordEncoder` built explicitly with the id `argon2@SpringSecurity_v5_8`. The map holds only that encoder, so no `{noop}` or other weak prefix is accepted. A later algorithm change adds a map entry and needs no migration.
- **Rationale**: The policy allows passwords of up to 128 characters (FR-003). bcrypt uses only the first 72 bytes, so it would silently ignore the end of a long password. Argon2 has no such limit and is permitted by Constitution VI. The Spring defaults (16 MiB memory, 2 iterations, parallelism 1) keep one hash in the tens of milliseconds, well inside the 1-second sign-in target (SC-004). The per-address limit (A-11) bounds how many hashes run at once.
- **Alternatives**:
  - `PasswordEncoderFactories.createDelegatingPasswordEncoder()`. Rejected: its default id is `bcrypt` (**Verified** in `spring-security-crypto-7.1.1.jar`), which brings back the 72-byte problem.
  - bcrypt with a SHA-256 pre-hash. Rejected: extra custom code to avoid one dependency.
- **Evidence**: `Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()` and the `DelegatingPasswordEncoder(String, Map)` constructor exist in 7.1.1 (**Verified**). Hash time on the target machine is **Unverified**. Gate: quickstart step 9. If one hash takes more than about 250 ms, lower the memory parameter and record the value here.

## A-4. Password policy and the common-password list

- **Decision**:
  - Normalize the password with Unicode NFKC before checking and before hashing.
  - Count length in Unicode code points, 12 to 128.
  - Check against a bundled list in `backend/src/main/resources/auth/common-passwords.txt`, loaded once into a set at startup, compared case-insensitively, holding only entries of 12 characters or more.
- **Rationale**: A bundled list has no runtime dependency, no privacy exposure, and no outage mode. Entries shorter than 12 characters are already rejected by the length rule, so leaving them out keeps the file small.
- **Alternatives**: The Have I Been Pwned range API. Rejected: it sends a hash prefix of every new password to a third party, and sign-up would fail whenever that service is down (FR-028).
- **Evidence**: The list source is **Unverified**. The implementation must pick a list whose licence permits redistribution and record the source and licence in the file header.

## A-5. CSRF with a cookie session and a single-page app

- **Decision**:
  - `http.csrf(csrf -> csrf.spa())`.
  - Then `.csrfTokenRepository(...)` with a shared `CookieCsrfTokenRepository.withHttpOnlyFalse()` bean, so `AuthController` can rotate the token at sign-in with the same repository (A-6).
  - A small `CsrfCookieFilter` reads the token on every request, so the `XSRF-TOKEN` cookie is always set.
  - The frontend copies the cookie value into an `X-XSRF-TOKEN` header on every `POST` and `DELETE`.
  - A missing or invalid token returns `403` with code `CSRF_INVALID`.
- **Rationale**: This is the documented Spring pattern for a single-page app. The CSRF cookie is not the session credential, so letting scripts read it does not weaken A-1. The first call the app makes on load is `GET /api/auth/me`, which returns `401` for a visitor and still sets the cookie.
- **Details that matter**:
  - The token is rotated at sign-in. The frontend reads the cookie before each request and never caches it, so rotation does not break later requests.
  - The streaming chat `POST` uses `fetch`, so it can set the header (PRD section 12, "SSE and CSRF").
  - On a `403 CSRF_INVALID`, the client calls `GET /api/auth/me` once to get a fresh cookie, then retries the request once. This happens before any bytes are streamed.
- **Alternatives**: Disabling CSRF and relying on `SameSite=Lax`. Rejected: Constitution VI requires a CSRF token on state-changing calls.
- **Evidence** (**Verified** in `spring-security-config-7.1.1.jar` with `javap`):
  - `CsrfConfigurer.spa()` exists.
  - It sets `CookieCsrfTokenRepository.withHttpOnlyFalse()` and `CsrfConfigurer$SpaCsrfTokenRequestHandler`.
  - The handler's `handle` method does not load the deferred token. Without `CsrfCookieFilter`, a visitor's first `GET` would set no `XSRF-TOKEN` cookie, which is why the filter is kept.
  - The cookie behavior is **Unverified** in a running app. Gate: quickstart step 5 and `CsrfTest`.

## A-6. Auth endpoints and the security filter chain

- **Decision**:
  - A JSON `AuthController` handles `POST /api/auth/register`, `POST /api/auth/login`, and `GET /api/auth/me`.
  - Login calls an `AuthenticationManager` built on `DaoAuthenticationProvider`, a JDBC-backed `UserDetailsService`, and the `PasswordEncoder` from A-3.
  - On success, for both login and register, the controller:
    1. changes the session ID (`ChangeSessionIdAuthenticationStrategy`),
    2. rotates the CSRF token (`CsrfAuthenticationStrategy` with the shared repository),
    3. saves the `SecurityContext` explicitly through `HttpSessionSecurityContextRepository`,
    4. records `signedInAt` (A-7).
  - The principal kept in the session is an `AuthenticatedUser(id, email)` without the password hash. Its name (`Authentication.getName()`) is the user ID, so the web layer can read it through the plain servlet `Principal` (A-14).
  - Logout goes through the filter chain: `POST /api/auth/logout` invalidates the session, clears the context and the CSRF token, and returns `204` through `HttpStatusReturningLogoutSuccessHandler`. Logout without a session also returns `204`, so the call is idempotent.
  - Authorization rules:
    - `POST /api/auth/register` and `POST /api/auth/login` are public.
    - Async and error dispatches are permitted (A-14).
    - Every other path requires authentication.
    - Form login, HTTP Basic, and the default login page are disabled.
- **Rationale**: `DaoAuthenticationProvider` throws the same `BadCredentialsException` for an unknown user as for a wrong password, and runs a dummy hash for an unknown user, so the response time does not reveal registration (FR-008). Spring Security 6 and later does not save the context to the session automatically for custom login code, so the explicit save is required. Changing the session ID at sign-in prevents session fixation.
- **Alternatives**: Spring's built-in form login. Rejected: it redirects on success and failure, which does not suit a JSON API.
- **Evidence**: The classes named exist in 7.1.1 (**Verified** in the cached jars). The behavior is **Unverified** until it runs. Gate: `AuthControllerTest` and quickstart step 6.

## A-7. Session lifetime

- **Decision**:
  - Idle limit: `server.servlet.session.timeout=${SESSION_IDLE_TIMEOUT:8h}`.
  - Absolute limit: `SessionAbsoluteTimeoutFilter` reads the `signedInAt` session attribute, set at sign-in from the injected `Clock`. When the session is older than `support.auth.session.absolute-timeout` (default `7d`), the filter invalidates it. The filter is placed before `SecurityContextHolderFilter`, so the request then runs as anonymous and gets `401`.
- **Rationale**: The container tracks idle time, but not the total age since sign-in, so the absolute limit needs a small filter. Using the injected `Clock` lets tests advance time with the existing `MutableClock`.
- **Evidence**: `MutableClock` exists in `backend/src/test/java/ai/caramel/support/` (**Verified**). The `server.servlet.session.timeout` key (default `30m`) is in the Boot 4.1.1 metadata (**Verified**).

## A-8. Cookie attributes and local development

- **Decision**:
  - `server.servlet.session.cookie.http-only=true`.
  - `server.servlet.session.cookie.same-site=lax`.
  - `server.servlet.session.cookie.secure=${SESSION_COOKIE_SECURE:true}`.
  - `.env.example` documents `SESSION_COOKIE_SECURE=false` for local HTTP when a browser or `curl` rejects a secure cookie over plain HTTP.
- **Rationale**: Constitution VI allows `Secure` to be relaxed for local development by configuration only. With the default set to `true`, the unsafe state has to be chosen on purpose. Chrome and Firefox treat `http://localhost` as a trustworthy origin and accept secure cookies there.
- **Evidence**: The three `server.servlet.session.cookie.*` keys are in the Boot 4.1.1 metadata (**Verified**). Browser behavior on `localhost` is **Unverified**. Gate: quickstart step 5. Safari differs, and the documented override covers it.

## A-9. User store (changed)

- **Decision**:
  - **Database**: PostgreSQL 17 in every environment (constitution v2.2.0), accessed through Spring's `JdbcClient`. No JPA, no Hibernate, no embedded database.
  - **Development**: `compose.yaml` at the repository root:
    - one service, `postgres`, image `pgvector/pgvector:pg17`, port `5432:5432`;
    - a named volume `caramel-pgdata` mounted at `/var/lib/postgresql/data`;
    - a healthcheck running `pg_isready -U ${DB_USERNAME:-caramel} -d caramel`;
    - environment `POSTGRES_DB=caramel`, `POSTGRES_USER=${DB_USERNAME:-caramel}`, and `POSTGRES_PASSWORD=${DB_PASSWORD:?set DB_PASSWORD in .env}`.

    Docker Compose reads `.env` from the directory of the compose file, which is the repository root, so the database and the backend use the same `.env`.
  - **Connection settings** in `application.properties`:
    - `spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/caramel}`
    - `spring.datasource.username=${DB_USERNAME:caramel}`
    - `spring.datasource.password=${DB_PASSWORD:}`
    - `spring.datasource.hikari.connection-timeout=5s`, so an unavailable database produces a quick, friendly error instead of a 30-second wait.
  - **Docker Compose support**, through `spring-boot-docker-compose`:
    - `spring.docker.compose.file=../compose.yaml`, because the backend runs from `backend/`;
    - `spring.docker.compose.lifecycle-management=start-only`, so the database keeps running when the backend stops.

    The integration is skipped in tests by default (`spring.docker.compose.skip.in-tests=true`). When it is active, Boot takes the connection details from the compose service, which match the `DB_*` values. Developers who point `DB_URL` at another database, or who have no Docker, set `SPRING_DOCKER_COMPOSE_ENABLED=false`.
  - **Schema**: managed only by Flyway, from `backend/src/main/resources/db/migration` (the Flyway default location). `V1__create_users.sql` creates the `users` table from [data-model.md](data-model.md):
    - `id uuid primary key`
    - `email varchar(254) not null`
    - `password_hash text not null`
    - `created_at timestamptz not null default now()`
    - `create unique index users_email_lower_key on users (lower(email))`

    `spring.sql.init.mode=never` is set explicitly. No JPA is present, so there is no DDL auto-generation to turn off.
  - **IDs**: the server generates the user ID with `UUID.randomUUID()` (random version 4).
- **Rationale**: One small table does not justify an object-relational mapper. The constitution requires the same database engine everywhere, so the SQL that runs in tests is the SQL that runs in production. Flyway is required by the constitution, and adding it now costs one migration file.
- **Startup dependency**: Flyway migrates at startup, so the backend does not start without the database. This is intended. If the database becomes unavailable while the app is running, sign-up and sign-in return a friendly `503` (A-13), and users who are already signed in keep chatting, because sessions are in memory (spec Edge Cases).
- **Alternatives**:
  - Spring Data JPA. Rejected: heavier than one table needs.
  - Spring Data JDBC repositories. Rejected: `JdbcClient` with three queries is less code.
  - `schema.sql` initialization. Rejected: the constitution allows schema changes only through Flyway.
- **Gate**: Constitution VI requires the store technology to be recorded in `002-prd-user-auth.md` before implementation. The first implementation task does this (plan, Implementation order, step 0).
- **Evidence**:
  - **Verified** in the Boot 4.1.1 configuration metadata:
    - `spring.docker.compose.file`, a list of files;
    - `spring.docker.compose.lifecycle-management`, default `start-and-stop`, with `start-only` as a valid value;
    - `spring.docker.compose.skip.in-tests`, default `true`;
    - `spring.flyway.locations` and `spring.flyway.enabled`.
  - **Unverified**:
    - That Boot accepts the relative path `../compose.yaml` when it runs from `backend/`. Gate: quickstart step 2.
    - That the `pgvector/pgvector:pg17` image starts and passes its healthcheck. Gate: quickstart step 1.
  - **Environment**: the Docker engine was not running on this machine on 2026-11-28 (`docker version` could not reach the daemon socket). It must be started before the backend runs or any backend test runs.

## A-10. Conversation ownership and memory scoping

- **Decision**:
  - `ConversationRegistry` stores the owner's user ID in each entry. The first accepted `POST` for an identifier binds it to that user. The binding is created atomically by `computeIfAbsent`, so two users racing for a new identifier cannot both own it.
  - Any request by a different user for a bound identifier raises `ConversationNotFoundException`, which is mapped to `404 CONVERSATION_NOT_FOUND`. This check runs before the busy check, before memory is read, and before the model is called.
  - The chat service receives the user ID as a plain `String` argument. Chat memory is stored under the key `userId + ":" + conversationId`.
  - `DELETE` of an unknown identifier now returns `404`, like a not-owned one, so a probing user cannot tell the two apart.
  - The binding is released when the owner clears the conversation, when idle expiry removes it, or on restart. Sign-out does not release it.
- **Rationale**:
  - The binding gives the 404 that Constitution VI requires.
  - The composite memory key is defense in depth: even a registry bug cannot let two users share a history (FR-018).
  - The binding lives in the registry that already tracks in-flight turns. Since feature 003, `ChatService` reads and writes memory itself (no `MessageChatMemoryAdvisor`), so the memory key is built in one place, in `ChatService`.
- **Residual risk**: A user who probes with an unused identifier binds it. The web client uses `crypto.randomUUID()`, which has 122 random bits, so guessing a real user's identifier is not feasible. A caller who chooses a predictable identifier accepts that it can be probed.
- **Alternatives**:
  - Memory keyed by the identifier alone. Rejected: no defense in depth.
  - Ownership in the database. Rejected: FR-038 and Constitution V.
- **Evidence** (**Verified** by reading the current code):
  - `ConversationRegistry` is keyed by `conversationId`. `tryBeginTurn` uses `computeIfAbsent`. `commitTurn` and `remove` synchronize on the entry.
  - `ChatService.stream(conversationId, message)` calls `chatMemory.get(conversationId)` and, inside `commitTurn`, `chatMemory.add(conversationId, ...)`. `clear` calls `remove` and then `chatMemory.clear`.
  - `ConversationExpiryTask` calls `chatService.clear(conversationId)` for each ID from `idleBefore`.

## A-11. Rate limits

- **Decision**:
  - Extract the sliding-window logic in `RateLimitFilter` into a reusable `SlidingWindowLimiter` in the `web` package.
  - **Chat**: `RateLimitFilter` keys on the authenticated user ID instead of the client address. It reads the ID with `request.getUserPrincipal().getName()`, which Spring Security's request wrapper provides, so the `web` package needs no security import for this. The default stays at 20 per minute (`support.rate-limit.per-minute`). `trust-forwarded-for` is now used only by the auth limiter.
  - **Auth, per client address** (`AuthRateLimitFilter` in the `auth` package): sign-in 10 per minute and sign-up 5 per hour.
  - **Auth, per email address**: sign-up is limited to 5 per hour per normalized email, in `AuthService` after the body is parsed (spec FR-022, added in the spec refresh). Per-email limiting for sign-in is the throttle in A-12.
  - All limits are configurable under `support.auth.rate-limit.*`.
- **Rationale**: The existing filter already implements the contract (`429` with `Retry-After` and a `RATE_LIMITED` body). Reusing it avoids a second implementation. Spring Security's filter chain is registered at order `-100`. `RateLimitFilter` is a plain `@Component` filter with the default lowest precedence, so it runs after the security filters and the user is already known when it runs.
- **Trade-off**: A per-address sign-up limit penalizes users behind a shared network. Sign-ups are rare, and the constitution names this limit as the baseline bot mitigation. Email verification and CAPTCHA are revisited before any public deployment with open registration.
- **Evidence**: The existing filter was reviewed (**Verified**). The filter ordering is **Unverified** until it runs. Gate: the `RateLimitFilterTest` update (two users on one address).

## A-12. Brute-force protection per account

- **Decision**: `LoginThrottle`, in process memory, tracks failed sign-ins per normalized email address, whether or not the address is registered. After 5 failures within 15 minutes, further attempts are refused with `429` and `Retry-After`, without checking the password. The wait starts at 30 seconds and doubles with each further failure, up to 15 minutes. A successful sign-in clears the count. Idle entries are purged.
- **Rationale**: Unregistered addresses are tracked the same way as registered ones, so the response is identical and the throttle does not reveal registration (FR-008). A capped, increasing delay limits what an attacker gains by locking a victim out on purpose, compared with a permanent lockout.
- **Known weakness**: An attacker can keep one chosen account in a delay of up to 15 minutes. The refreshed spec records this as accepted for the MVP (Assumptions, "Brute-force thresholds").
- **Evidence**: The thresholds come from the spec (FR-023). The state is lost on restart, which is accepted.

## A-13. Error responses

- **Decision**:
  - All error bodies use the existing `ApiError` record in `web`. Its shape `{ code, message, retryAfterSeconds }` is unchanged. It gains an optional `fieldErrors` list, which is omitted when empty, so chat error bodies stay byte-for-byte the same.
  - `code` becomes a `String` built from either enum, so the `chat` package does not depend on the auth codes, and the auth package does not add codes to `ChatErrorCode`.
  - **Auth codes** (`AuthErrorCode` in `auth`):

    | Code | Status | When |
    |------|--------|------|
    | `UNAUTHENTICATED` | `401` | No session, or the session expired or ended. Also used on chat endpoints. |
    | `INVALID_CREDENTIALS` | `401` | Wrong password or unknown email. One message. |
    | `EMAIL_UNAVAILABLE` | `409` | Sign-up for a registered address. Neutral message (FR-006). |
    | `WEAK_PASSWORD` | `400` | Too short, too long, or on the common-password list. Has a field error. |
    | `INVALID_REQUEST` | `400` | Malformed body or badly formed email. Has field errors. |
    | `RATE_LIMITED` | `429` | Address limit, per-email sign-up limit, or sign-in throttle. Includes `retryAfterSeconds`. |

  - **Supporting codes**, needed by decisions kept from the first plan:

    | Code | Status | Source |
    |------|--------|--------|
    | `CSRF_INVALID` | `403` | A-5. Written by the access-denied handler. |
    | `SERVICE_UNAVAILABLE` | `503` | The account database is unreachable (spec Edge Cases). |
    | `CONVERSATION_NOT_FOUND` | `404` | A-10. Added to `ChatErrorCode`. |

  - `JsonAuthenticationEntryPoint` returns `401 UNAUTHENTICATED` as JSON, with no `WWW-Authenticate` header, so the browser never shows its own login dialog. The chain never redirects and never serves an HTML login page (form login, HTTP Basic, and the default login page are disabled).
  - `JsonAccessDeniedHandler` returns `403 CSRF_INVALID`. No endpoint uses roles, so the only access denial is a CSRF failure.
  - One ordering detail matters. `CsrfFilter` runs before the authorization filter, so a signed-out request to a protected path with no CSRF header would be refused with `403` before the session check runs. Constitution VI requires `401` for unauthenticated calls. So when the CSRF check fails on a protected path (anything other than `register`, `login`, and `logout`) and the request has no authenticated user, `JsonAccessDeniedHandler` delegates to the entry point and returns `401 UNAUTHENTICATED`. A signed-in user with a bad token still gets `403 CSRF_INVALID`, and so does a visitor on `register`, `login`, or `logout`. `ChatEndpointsAuthTest` covers both the "no session, no token" and the "no session, valid token" cases.
  - `GlobalExceptionHandler` is restricted to `ChatController` (`@RestControllerAdvice(assignableTypes = ChatController.class)`), so its chat-specific `INVALID_REQUEST` text is never shown on an auth form. It gains `ConversationNotFoundException` to `404`, and it re-throws `AuthenticationException` and `AccessDeniedException` instead of turning them into `500`. A separate `AuthExceptionHandler` covers `AuthController`.
- **Rationale**: The existing catch-all `@ExceptionHandler(Exception.class)` returns `500`. If a security exception reached it, a `401` or `403` would become a `500`. Using one error record keeps the frontend parsing in one place.
- **Evidence**: The catch-all and the `ApiError(ChatErrorCode, String, Integer)` record were **Verified** in `backend/src/main/java/ai/caramel/support/web/`.

## A-14. Authentication with streamed responses

- **Decision**:
  - `ChatController` takes a `java.security.Principal` argument and reads `principal.getName()`, the user ID, on the request thread, before it calls `chatService.stream`. The reactive pipeline never touches the security context.
  - The `chat` package never imports `org.springframework.security`. `ChatLayerHasNoSecurityImportsTest` scans `backend/src/main/java/ai/caramel/support/chat/` and fails on any such import.
  - The filter chain permits `DispatcherType.ASYNC` and `DispatcherType.ERROR`. The request was authorized at its first dispatch, so a reply that started while the user was signed in finishes, or ends with the existing `error` event, even if the session ends meanwhile (spec FR-015, User Story 3 scenario 6). The next request returns `401`.
- **Rationale**: Spring Security 6 and later also authorizes async dispatches. A streamed MVC reply completes with an async dispatch, so without the permit, a session that ends mid-stream could turn the end of an already committed stream into a `401`. Capturing the ID early removes any dependence on thread-bound context.
- **Evidence**: **Unverified** until it runs. Gate: `StreamingFlushTest`, extended to sign in, sign out from a second request while the stream is open, and check that the stream still ends with `done` and the next `POST` returns `401`.

## A-15. Default generated user

- **Decision**: Define our own `UserDetailsService` bean (JDBC-backed) and our own `AuthenticationManager` bean. Spring Boot's `UserDetailsServiceAutoConfiguration` then backs off and does not create an in-memory user or log a generated password. A test fails if the startup log contains "Using generated security password".
- **Rationale**: Otherwise Boot creates a user with a random password and prints it to the log, which puts a credential in the log (Constitution II).
- **Evidence**: The class is `org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration` in `spring-boot-security-4.1.1.jar`, and it creates an `InMemoryUserDetailsManager` (**Verified** with `javap`). That it backs off is **Unverified** until it runs. The log assertion in `AuthLogLeakTest` is the safety net.

## A-16. Logging and the secret scan

- **Decision**:
  - Set `logging.level.org.springframework.security=WARN` explicitly.
  - Log one line per security event (sign-up, failed sign-in, throttle engaged), with the user ID, or the email address where no ID exists. Never log passwords, session IDs, or CSRF tokens.
  - `AuthLogLeakTest` captures the log while it signs up, signs in, fails a sign-in, and signs out, and fails if the password, the session ID, or the CSRF token appears.
  - Extend `frontend/scripts/verify-no-secrets.mjs` so it also fails if any file under `frontend/src/` mentions `localStorage` or `sessionStorage` (Constitution VI). It scans `src/` rather than `dist/`, because library code in `dist/` may mention these names for unrelated reasons.
- **Evidence**: The existing script was reviewed (**Verified**). Today it scans only `dist/`, for the provider key.

## A-17. Password reset (changed: out of scope)

- **Decision**: Password reset is **out of scope for this iteration** (constitution v2.2.0 Principle I, spec FR-036). No reset endpoints, no token table, no mail dependency, no `SessionRegistry`. The sign-in screen shows the plain text "Contact support to reset your password" (FR-036).
- **Future note** (for the feature that adds reset, not designed further here):
  - Store only a hash of a random, single-use token, with a 60-minute expiry (deferred FR-026).
  - Put the token in the URL fragment, so it never reaches server logs or `Referer` headers.
  - Send mail asynchronously behind a small interface, so the response time does not reveal registration.
  - End all of the user's other sessions after a reset (deferred FR-027). This needs a `SessionRegistry`.
  - Add the reset table with a new Flyway migration (`V2__...`).
  - Choose an SMTP provider first. Its credentials go in `.env` with placeholders in `.env.example`.

## A-18. Frontend structure

- **Decision**:
  - No router library. `AuthProvider` holds `status` (`loading`, `signedOut`, `signedIn`) and the user's email and ID. `App` chooses between the session check indicator, the sign-in or sign-up screen, and the chat.
  - `authClient.ts` makes the register, login, logout, and me calls with `credentials: 'same-origin'`. It reads the `XSRF-TOKEN` cookie at request time and sends `X-XSRF-TOKEN` on `POST` and `DELETE`. `chatClient.ts` uses the same helper.
  - On a `401` while chatting, `chatClient.ts` throws `SessionExpiredError`. `useChat`:
    - keeps the transcript,
    - removes the turn the server refused,
    - puts its text back in the message box (the composer becomes controlled by `useChat`),
    - and asks `AuthProvider` to show the sign-in form as an overlay above the chat (FR-015).

    After the user signs in again as the same user, the overlay closes and the draft can be sent without retyping.
  - If a different user signs in from the overlay, the transcript is cleared and a new conversation ID is created, but the unsent text stays in the message box (spec Edge Cases).
  - Explicit sign-out unmounts the chat, which clears all chat state. Before signing out, the client sends a best-effort `DELETE` for the current conversation.
- **Rationale**: Keeping the chat mounted is the simplest way to satisfy FR-015. A router would add a dependency for three screens.
- **Accessibility**: Labeled inputs. `autocomplete` values `email`, `current-password`, and `new-password` (FR-035). Field errors linked with `aria-describedby`. Focus moves to the first invalid field. Form-level errors are announced in an `aria-live` region (FR-039). The session-check indicator is announced once (FR-034). The overlay is a modal dialog that traps focus and returns it on close.
- **Evidence** (**Verified** by reading the code):
  - `useChat` holds the transcript, the phase, and the conversation ID.
  - `send` adds the user message and an empty assistant message before the request starts.
  - `Composer` holds its own text state and clears it on submit, so that state must move into `useChat` for the draft to survive a `401`.
  - `chatClient.ts` turns every non-OK response into `ChatApiError` and sends no CSRF header.

## A-19. Testing strategy and effect on existing tests (changed)

- **Decision**:
  - **Shared database for tests**: one `backend/src/test/java/ai/caramel/support/TestcontainersConfiguration.java`:
    - annotated `@TestConfiguration(proxyBeanMethods = false)`;
    - one `@Bean @ServiceConnection PostgreSQLContainer`, built from `DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres")`.

    The class is `org.testcontainers.postgresql.PostgreSQLContainer`; Testcontainers 2.x moved it there from `org.testcontainers.containers`.
  - **One container per test run**: the tests start several distinct Spring contexts, because they use different `properties` and mocks. To keep a single container:
    - the container is a `static final` field, started once;
    - the `@Bean` method returns it and is declared `@Bean(destroyMethod = "")`, so closing one cached context does not stop the shared container;
    - Testcontainers' Ryuk sidecar removes it when the JVM exits.
  - **Every `@SpringBootTest` imports it** with `@Import(TestcontainersConfiguration.class)`.
  - **Auth test helper**: `AuthTestSupport` builds a signed-in request for a given user ID (`spring-security-test`'s `authentication(...)` post-processor with an `AuthenticatedUser`, plus `csrf()`).
- **Existing tests that start the full context** and need the import (**Verified**: every `@SpringBootTest` in `backend/src/test`):

  | Test | Other change needed |
  |------|---------------------|
  | `chat/ConversationIsolationTest` | `stream(userId, conversationId, message)` |
  | `chat/MemoryWindowTest` | `stream(userId, ...)`, memory read with the composite key |
  | `web/ClearConversationTest` | signed-in request with CSRF; unknown id now `404` |
  | `web/ConversationBusyTest` | signed-in request with CSRF |
  | `web/StreamingFlushTest` | signed-in request with CSRF; extended for A-14 |
  | `web/ApiKeyLeakTest` | signed-in request with CSRF |
  | `live/ProviderSmokeIT` | import only (runs only with a key) |
  | `live/ThinkingSmokeIT` | import only, or `stream(userId, ...)` if it calls the service |
  | `live/GuardrailEvalIT` | `stream(userId, conversationId, turn)` |

- **Other existing tests affected** (**Verified**):

  | Test | Change |
  |------|--------|
  | `web/ChatControllerStreamTest` (`@WebMvcTest`, no database) | `@Import(SecurityConfig.class)` and mocks for the beans it needs, signed-in requests with CSRF, `stream(any(), any(), any())` |
  | `web/RateLimitFilterTest` | key by user ID; two users on one address |
  | `chat/ChatServiceStreamTest`, `ChatServiceFailureTest`, `ChatServiceThinkingTest` | new `stream` and `clear` signatures. `ChatServiceThinkingTest` overrides `clear(String)` in a subclass, and that override must change too. |
  | `chat/ConversationRegistryCommitTest`, `ConversationExpiryTest` | `tryBeginTurn(userId, conversationId)`; expiry clears by owner and id |
  | `TestSettings` | unchanged unless `SupportProperties` gains fields |

- **Required new tests** (Constitution VI, one class each, so each runs alone):
  - `ChatEndpointsAuthTest`: `401` on `POST /api/chat` and `DELETE /api/chat/{id}` without a session and with an ended session, with no model call.
  - `ConversationOwnershipTest`: `404` for another user's read, continue, and delete, with the owner's memory unchanged, and the delete response identical to the unknown-id response.
  - `PasswordHashStorageTest`: after sign-up, the `users` row holds an `{argon2@SpringSecurity_v5_8}` hash, the password itself appears nowhere in the row, and two accounts with the same password have different hashes.
  - `SessionCookieTest`: the `Set-Cookie` from register and login has `HttpOnly`, `SameSite=Lax`, and `Secure`, and no response body contains the session ID.
- **Additional tests**:
  - `CsrfTest`: `403` without a token, and the `XSRF-TOKEN` cookie on the first `GET`.
  - `AuthControllerTest`: register, login, me, and logout. Same message for an unknown email and a wrong password. `WEAK_PASSWORD` and `INVALID_REQUEST` field errors. `EMAIL_UNAVAILABLE`. Case-insensitive email.
  - `PasswordEncoderTest`: a 128-character password round-trips. A password that differs only in its last character is rejected.
  - `PasswordPolicyTest`.
  - `LoginThrottleTest`, with `MutableClock`.
  - `SessionExpiryTest`: idle and absolute expiry, with `MutableClock`.
  - `AuthRateLimitFilterTest`: per-address and per-email limits.
  - `AuthLogLeakTest`: no password, session ID, CSRF token, or generated-password line in the log.
  - `ChatLayerHasNoSecurityImportsTest`.
  - `FlywayMigrationTest`: the `users` table and the `lower(email)` unique index exist, and a second sign-up with a different case violates the index.
  - `AuthWithoutProviderTest`: sign-up, sign-in, and sign-out succeed with the model mocked to fail (SC-007).
  - `SseContractUnchangedTest`: the event names and payloads with a signed-in user match 001 and 003 (SC-012). This can be an assertion added to `ChatControllerStreamTest`.
- **Evidence**:
  - **Verified** with `javap`:
    - `PostgreSQLContainer` is in `org.testcontainers.postgresql` in `testcontainers-postgresql-2.0.5.jar`, with `PostgreSQLContainer(DockerImageName)` and `PostgreSQLContainer(String)` constructors;
    - `DockerImageName.parse(String)` and `asCompatibleSubstituteFor(String)` exist;
    - `@ServiceConnection` is `org.springframework.boot.testcontainers.service.connection.ServiceConnection` in `spring-boot-testcontainers-4.1.1.jar`.
  - **Unverified** (before T010): that only one container starts for the whole run. Gate: quickstart step 3 checks `docker ps` during the run, or the log, for one `pgvector/pgvector:pg17` container.
  - Verified 2026-11-28: one container per test run (1 start lines). Full `mvn -B test` (63 tests, 0 failures, 0 skipped, live tests included) logged exactly one `Creating container for image: pgvector/pgvector:pg17` line, counted in that run's log only (task T010).
