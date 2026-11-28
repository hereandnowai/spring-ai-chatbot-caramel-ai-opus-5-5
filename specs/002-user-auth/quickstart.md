# Quickstart: Validating User Authentication

**Plan**: [plan.md](plan.md) | **Contracts**: [contracts/](contracts/) | **Data model**: [data-model.md](data-model.md) | **Refreshed**: 2026-11-28

This is a validation guide. It describes how to prove the feature works end to end once it is built, and it contains no implementation code. Commands for the existing app are in `CLAUDE.md`. The files and settings named below do not exist until the feature is implemented.

Steps marked **Gate** close an item that research marked **Unverified**. Run them early.

## Prerequisites

- Java 21, Maven 3.9, Node 22 (installed here: OpenJDK 21.0.13, Maven 3.9.12, Node 22.22.2).
- **A running Docker engine.** The development database runs from `compose.yaml`, and every backend test that starts the Spring context uses Testcontainers (research A-9, A-19). On 2026-11-28 the Docker daemon on this machine was not running, so start Docker Desktop first.
- Network access on the first build, for `bcprov-jdk18on` 1.87 and the `pgvector/pgvector:pg17` image.
- A Google AI Studio key in `.env`, as in 001. The backend refuses to start without it. Steps that only touch sign-up, sign-in, ownership, and limits use a mocked model in automated tests and do not call the provider.
- `curl` and `jq` for the HTTP checks.
- Port 5432 free. Other copies of this project on the same machine may use it. If it is taken, wait for it to free up, or stop your own earlier database with `docker compose down`.

## 1. Configure and start the database

Add these placeholders to `.env.example`, then copy them into `.env` with real values:

| Variable | Example placeholder | Notes |
|----------|---------------------|-------|
| `DB_URL` | `jdbc:postgresql://localhost:5432/caramel` | Optional; this is the default. |
| `DB_USERNAME` | `caramel` | Also used by `compose.yaml` as `POSTGRES_USER`. |
| `DB_PASSWORD` | `change-me` | Required by `compose.yaml` (`POSTGRES_PASSWORD`). A secret (Constitution II). |
| `SESSION_COOKIE_SECURE` | `true` | Set to `false` only for local HTTP when a browser or `curl` refuses a secure cookie. |

From the repository root:

```bash
docker compose up -d
docker compose ps          # postgres is "healthy"
docker compose logs -f postgres   # Ctrl+C to stop following
```

**Expected**: the `postgres` service reports `healthy` (the `pg_isready` healthcheck passes). `.env` is still git-ignored, and `.env.example` has a placeholder for every new variable and no real value.

Stop it later with `docker compose down`. The named volume keeps accounts. `docker compose down -v` deletes them.

## 2. Gate: build, migrate, and start the backend

```bash
cd backend && mvn -q -B -DskipTests package
cd backend && mvn spring-boot:run 2>&1 | tee ../backend.log
```

**Expected**:

- The build succeeds with the new dependencies (research A-2).
- The log shows Flyway applying `V1__create_users.sql` on the first start, and "Schema "public" is up to date" on later starts.
- The backend listens on 8082.
- With `spring-boot-docker-compose`, the backend finds `../compose.yaml` and reuses the running container (`lifecycle-management=start-only`). This proves the relative path works from `backend/` (research A-9).
- The log does not contain "Using generated security password" (research A-15):

```bash
grep -i "generated security password" backend.log || echo "none (good)"
```

Confirm the table and index:

```bash
docker compose exec postgres psql -U caramel -d caramel -c '\d users'
```

**Expected**: columns `id uuid`, `email varchar(254)`, `password_hash text`, `created_at timestamptz` with default `now()`, and a unique index on `lower(email)`. `backend.log` is not committed (`*.log` is git-ignored).

## 3. Run all automated tests

With Docker running:

```bash
cd backend && mvn -q -B test
cd frontend && npm test
cd frontend && npx tsc --noEmit
```

**Expected**: all pass. Live provider tests are skipped without a key, as before. While the backend tests run, `docker ps` shows exactly one `pgvector/pgvector:pg17` container started by Testcontainers, plus the Ryuk sidecar (gate for research A-19). Run `PasswordEncoderTest` first (`mvn -B test -Dtest=PasswordEncoderTest`). A 128-character password round-trips, and one that differs only in its last character is rejected (research A-3).

## 4. The four constitution tests

Constitution VI requires these before merge. Each has its own class and runs alone with `mvn -B test -Dtest=<Class>`.

| # | Requirement (spec scenario) | Test class | Automated check |
|---|-----------------------------|-----------|-----------------|
| 1 | `401` for unauthenticated calls to both chat endpoints (US4 scenario 5) | `ChatEndpointsAuthTest` | `POST /api/chat` and `DELETE /api/chat/{id}`, each with no session (with and without a CSRF token) and with an ended session. Expect `401 UNAUTHENTICATED`, no stream, no memory change, and no model call. |
| 2 | `404` for cross-user read, continue, and delete (US4 scenario 6) | `ConversationOwnershipTest` | User A completes a reply on X. User B sends on X (read and continue) and deletes X. Expect `404 CONVERSATION_NOT_FOUND`, no content from X, A's memory unchanged, and a delete body identical to an unknown-id delete. |
| 3 | Password stored as a hash only (US1 scenario 5) | `PasswordHashStorageTest` | After sign-up, the `users` row in the Testcontainers database holds an `{argon2@SpringSecurity_v5_8}` hash. The password appears in no column and no response. Two accounts with the same password have different hashes. |
| 4 | Session cookie is `HttpOnly` (US3 scenario 5) | `SessionCookieTest` | The `Set-Cookie` from register and login has `HttpOnly`, `SameSite=Lax`, and `Secure`. No response body contains the session ID. |

Manual checks for the same four, against the running app from step 2, follow.

### 4a. Manual: `401` on both chat endpoints

```bash
CID=$(uuidgen | tr 'A-Z' 'a-z')
curl -si -c /tmp/anon.jar http://localhost:8082/api/auth/me | head -1        # 401
TOKEN=$(awk '$6=="XSRF-TOKEN"{print $7}' /tmp/anon.jar)
curl -si -b /tmp/anon.jar -H "X-XSRF-TOKEN: $TOKEN" -H 'Content-Type: application/json' \
  -d "{\"conversationId\":\"$CID\",\"message\":\"hi\"}" http://localhost:8082/api/chat | head -1
curl -si -X DELETE -b /tmp/anon.jar -H "X-XSRF-TOKEN: $TOKEN" http://localhost:8082/api/chat/$CID | head -1
curl -si -X DELETE http://localhost:8082/api/chat/$CID | head -1               # no cookie, no token
```

**Expected**: every status line is `401`. The bodies have code `UNAUTHENTICATED`, and there is no `WWW-Authenticate` header and no redirect.

### 4b. Manual: `404` for another user's conversation

Register two users with two jars (step 5 shows the register call): `/tmp/a.jar` for `ana@example.com` and `/tmp/b.jar` for `ben@example.com`. Re-read each jar's `XSRF-TOKEN` after sign-in.

| Step | Expected |
|------|----------|
| A `POST /api/chat` on `$CID`, "My name is Ana. Remember it." | `200`, stream ends with `done` |
| B `POST /api/chat` on `$CID`, "What is my name?" (read and continue) | `404 CONVERSATION_NOT_FOUND`, no stream, no mention of Ana |
| B `DELETE /api/chat/$CID` | `404`, body identical to the next row |
| B `DELETE /api/chat/<a fresh uuid>` | `404` |
| A `POST /api/chat` on `$CID`, "What is my name?" | Reply uses the earlier context (A's memory unchanged) |
| A `DELETE /api/chat/$CID` | `204` |
| B `POST /api/chat` on `$CID` | `200`, and the reply has no context from A (US4 scenario 4) |

### 4c. Manual: password stored only as a hash

```bash
docker compose exec postgres psql -U caramel -d caramel -c \
  "select email, left(password_hash, 30) as hash_prefix from users;"
docker compose exec postgres psql -U caramel -d caramel -tc \
  "select count(*) from users where password_hash like '%correct-horse-battery-staple-42%';"
```

**Expected**: each hash starts with `{argon2@SpringSecurity_v5_8}$argon2id$`, and the count is `0`.

### 4d. Manual: `HttpOnly` session cookie

In the step 5 register response, the `Set-Cookie: JSESSIONID=...` header contains `HttpOnly`, `SameSite=Lax`, and `Secure` (unless you set `SESSION_COOKIE_SECURE=false`). In the browser (step 7), the developer tools show the session cookie as `HttpOnly`, and `document.cookie` in the console shows `XSRF-TOKEN` but not `JSESSIONID`.

## 5. Gate: session cookie and CSRF cookie

```bash
curl -si -c /tmp/a.jar http://localhost:8082/api/auth/me
```

**Expected**: `401`, body code `UNAUTHENTICATED`, no `WWW-Authenticate` header, and a `Set-Cookie: XSRF-TOKEN=...` header. This proves `CsrfCookieFilter` sets the cookie for a visitor (research A-5).

```bash
TOKEN=$(awk '$6=="XSRF-TOKEN"{print $7}' /tmp/a.jar)
curl -si -b /tmp/a.jar -c /tmp/a.jar -H "X-XSRF-TOKEN: $TOKEN" -H 'Content-Type: application/json' \
  -d '{"email":"Ana@Example.com","password":"correct-horse-battery-staple-42"}' \
  http://localhost:8082/api/auth/register
```

**Expected**:

- `201` and body `{ "id": "...", "email": "ana@example.com" }`, in lower case.
- A session `Set-Cookie` with `HttpOnly`, `SameSite=Lax`, and `Secure`.
- A new `XSRF-TOKEN` cookie.

If `curl` does not send the secure cookie back over HTTP, set `SESSION_COOKIE_SECURE=false` in `.env` and restart. Record whether Chrome and Firefox accepted the secure cookie on `http://localhost` (research A-8).

## 6. CSRF and auth endpoints

| Check | Command outline | Expected |
|-------|-----------------|----------|
| No CSRF header, signed in | `POST /api/chat` with the session jar, no `X-XSRF-TOKEN` | `403 CSRF_INVALID` |
| Valid | `POST /api/chat` with session and header | `200`, `text/event-stream`, events `thinking`/`token`/`done` as in 001 and 003 |
| Wrong password | `POST /api/auth/login` | `401 INVALID_CREDENTIALS`, "Email or password is incorrect" |
| Unknown email | `POST /api/auth/login` | Same status, code, and message as the row above |
| Short password | `POST /api/auth/register` with 11 characters | `400 WEAK_PASSWORD`, field error on `password` |
| Bad email | `POST /api/auth/register` with `not-an-email` | `400 INVALID_REQUEST`, field error on `email` |
| Duplicate | `POST /api/auth/register` with `ANA@example.com` | `409 EMAIL_UNAVAILABLE`, neutral message, no second row |
| Logout | `POST /api/auth/logout`, then `GET /api/auth/me` with the old jar | `204`, then `401` (US2 scenario 8) |

The token changes at sign-in. Re-read the jar before the next call (research A-5).

## 7. Primary flow in the browser (SC-003, User Stories 1 to 3)

Start the frontend from `frontend/` with `npm run dev`. The full app can also be started with `./run.sh` after `docker compose up -d`.

1. Open `http://localhost:5173/`. **Expected**: "Checking your session…" briefly, then the sign-in screen with no chat (FR-031, FR-034). The text "Contact support to reset your password" is plain text and cannot be reached with Tab (FR-036).
2. Choose "Sign up". **Expected**: the typed email is kept and the password field is cleared (FR-032). Enter a valid email and a password of 12 or more characters. **Expected**: the chat opens without a page reload (FR-009), and the header shows the email and "Sign out" beside "New chat" (FR-033).
3. Send "How do I handle a 429 error?". **Expected**: the thinking or the answer starts within 2 seconds (SC-005).
4. Reload. **Expected**: still signed in, with a new empty chat (FR-010).
5. Developer tools, Application tab. **Expected**: the session cookie is `HttpOnly`, and local storage and session storage hold nothing from this app.
6. "Sign out". **Expected**: the sign-in screen replaces the chat. Press Back. **Expected**: no chat content (US2 scenario 5).
7. Sign up again with the same email. **Expected**: the neutral message from FR-006, and no second account.

Time steps 2 to 6. **Expected**: under 3 minutes in total.

## 8. Gate: streaming while the session ends (research A-14)

Start a long reply as user A in one terminal (`curl -N ...`). While it streams, `POST /api/auth/logout` with the same jar from a second terminal.

**Expected**: the first stream still ends with `done` (or the existing `error` event) in the 001 and 003 formats. The next `POST /api/chat` with that jar returns `401`. `StreamingFlushTest` automates this.

## 9. Gate: latency (SC-004, SC-005)

- Sign-in: `curl -s -o /dev/null -w '%{time_total}\n' ... /api/auth/login`. **Expected**: under 1 second, including hashing.
- One Argon2 hash: from the `PasswordEncoderTest` timing. **Expected**: about 250 ms or less. If slower, lower the Argon2 memory setting and record the value in research A-3.
- Ten chat messages as a signed-in user. **Expected**: at least 9 of 10 show the first visible output within 2 seconds.

## 10. Limits and throttle (User Story 5, SC-008, SC-009)

1. As user A, send 21 messages within a minute. **Expected**: the 21st gets `429` with `Retry-After`.
2. Immediately, as user B from the same address, send one message. **Expected**: it succeeds.
3. Send 6 wrong passwords for one email, then the right one. **Expected**: `429` with `Retry-After` from the sixth attempt, including the correct password, until the delay passes. The delay grows and never exceeds 15 minutes.
4. Repeat with an unregistered email. **Expected**: the same responses.
5. Send 6 sign-ups from one address within an hour (different emails). **Expected**: the sixth gets `429`.
6. Send 6 sign-ups for one email within an hour. **Expected**: the sixth gets `429` (FR-022).

## 11. Database unavailable

With the backend running and a user signed in, run `docker compose stop postgres`.

**Expected**:

- Sign-up and sign-in in a second browser show the friendly "service unavailable" message with a way to try again (`503 SERVICE_UNAVAILABLE`), within about 5 seconds.
- The signed-in user can keep chatting.

Then run `docker compose start postgres`. **Expected**: sign-in works again without restarting the backend.

## 12. Accounts survive a restart (FR-020)

Stop the backend (Ctrl+C) and start it again.

**Expected**: the old browser session is gone, and the browser returns to the sign-in screen. The same email and password still work.

## 13. Secret and log scan (SC-006)

```bash
cd frontend && npm run build && npm run verify:no-secrets
grep -F -e 'correct-horse-battery-staple-42' \
        -e "$(awk '$6=="JSESSIONID"{print $7}' /tmp/a.jar)" \
        -e "$(awk '$6=="XSRF-TOKEN"{print $7}' /tmp/a.jar)" backend.log || echo "none (good)"
```

**Expected**: the scan passes. It now also fails if `frontend/src/` mentions `localStorage` or `sessionStorage` (research A-16). The grep finds no password, session ID, or CSRF token in the log.

## 14. Accessibility (SC-010)

Using only the keyboard, complete sign-up, sign-in, and sign-out. With a screen reader on, submit the sign-in form with a wrong password.

**Expected**:

- Every field is reachable with Tab and has a label.
- The form error is announced, and focus moves to the first field with an error (FR-039).
- A password manager offers to fill and save the credentials (FR-035).

## 15. Expired session keeps the draft (User Story 3, FR-015)

Start the backend with `SESSION_IDLE_TIMEOUT=1m`. Sign in, send one message, wait more than a minute, then type and send a second message.

**Expected**:

- The sign-in form opens as an overlay above the kept transcript.
- The second message is back in the message box.
- After signing in again as the same user, the overlay closes and the message can be sent without retyping.

Repeat, signing in from the overlay as a different user. **Expected**: the old transcript is gone, a new conversation starts, and the unsent text is still in the message box.
