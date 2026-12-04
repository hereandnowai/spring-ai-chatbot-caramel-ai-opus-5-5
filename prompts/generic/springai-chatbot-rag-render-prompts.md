# Three prompts: build a Spring AI chatbot, turn it into a RAG knowledge bot, deploy it to Render

Paste each prompt into a coding agent that is running in the project folder. Run them in order. Each prompt builds on the code the one before it left behind.

| # | Prompt | What you get |
|---|---|---|
| 1 | [Generic chatbot](#prompt-1-generic-chatbot-react--spring-boot--spring-ai--openrouter) | A streaming, multi-turn "helpful assistant" chat: React + TypeScript frontend, Spring Boot + Spring AI backend, OpenRouter for the model |
| 2 | [Knowledge bot about Ruthran Raghavan (RAG)](#prompt-2-refactor-into-a-rag-knowledge-bot-about-ruthran-raghavan) | The same app, now answering only from a profile, with PDF and Markdown loading, chunking, OpenRouter embeddings, pgvector, top-k retrieval, re-ranking and source chips |
| 3 | [Deploy to Render for free with the Render MCP server](#prompt-3-deploy-to-render-free-tier-with-the-render-mcp-server) | One free Docker web service (backend and frontend together) plus a free Render Postgres with pgvector, deployed and verified through the Render MCP server |

The knowledge documents for prompt 2 are in [`knowledge-base/`](knowledge-base/):

- [`ruthran-raghavan-profile.md`](knowledge-base/ruthran-raghavan-profile.md)
- [`ruthran-raghavan-profile.pdf`](knowledge-base/ruthran-raghavan-profile.pdf), the same profile as a PDF, so both loaders get exercised

## Before you start

- Install JDK 21, Maven 3.9 or later, Node 22, Git, and Docker Desktop. Docker must be running for prompts 2 and 3.
- Get an OpenRouter API key from https://openrouter.ai/keys and add some credit. Embeddings and re-ranking are paid calls, but they cost very little.
- Never paste an API key into the chat. Each prompt tells the agent to read keys from `.env` (local) or from Render's dashboard (production).
- Start each prompt in a fresh session. Commit after each prompt finishes green.

---

## Prompt 1: Generic chatbot (React + Spring Boot + Spring AI + OpenRouter)

Run this in an empty folder, for example `ai-chatbot/`.

````text
You are building a small, production-quality full-stack chat application from scratch in the current (empty) folder. Work through the steps below in order. After each step, run the check named in that step and do not move on until it passes.

# What to build

A "helpful assistant" chatbot. A user types a question in a web page, and the answer streams back token by token. The conversation is multi-turn (the assistant remembers earlier messages in the same chat). A "New chat" button starts over.

Request path:
React + TypeScript SPA (Vite)  ->  HTTP POST + Server-Sent Events  ->  Spring Boot backend with Spring AI  ->  OpenRouter (OpenAI-compatible API)  ->  the chat model named in the config file

# Fixed technology choices (do not substitute)

- Backend: Java 21, Maven, Spring Boot 4.1.1, Spring AI 2.0.1 (import `org.springframework.ai:spring-ai-bom:2.0.1`). These two versions are known to work together. Do not upgrade or downgrade them.
- Model access: the Spring AI OpenAI starter `org.springframework.ai:spring-ai-starter-model-openai`, pointed at OpenRouter. In Spring AI 2.0 this starter uses the official OpenAI Java SDK, so the base URL must include `/api/v1`: `https://openrouter.ai/api/v1`. Do not add `/chat/completions` yourself.
- Web layer: `spring-boot-starter-webmvc` (Spring Boot 4 renamed `spring-boot-starter-web`). Stream with `Flux<ServerSentEvent<String>>` returned from an MVC controller.
- Frontend: React 19, TypeScript (strict), Vite. Run `npm create vite@latest frontend -- --template react-ts`. Use `react-markdown` + `remark-gfm` to render assistant answers. Never render raw HTML: no `rehype-raw`, no `dangerouslySetInnerHTML`.
- Tests: JUnit 5 + Mockito on the backend; Vitest + React Testing Library + jsdom on the frontend.

# Project layout (create exactly this)

```
.
├── .env.example            # OPENROUTER_API_KEY=your-key-here   (committed)
├── .env                    # real key, created by the human, git-ignored
├── .gitignore              # must ignore .env, target/, node_modules/, dist/
├── README.md               # setup, run, test, config
├── backend/
│   ├── pom.xml
│   └── src/main/java/com/example/chatbot/
│       ├── ChatbotApplication.java
│       ├── config/   AiConfig.java            (ChatClient + ChatMemory beans)
│       ├── chat/     ChatService.java         (prompting, memory, streaming, error mapping)
│       ├── web/      ChatController.java, HealthController.java, ChatRequest.java, ApiErrorMapper.java
│   └── src/main/resources/
│       ├── application.properties             (app settings, imports the AI config)
│       ├── ai-config.properties                (THE file a human edits to change models)
│       └── prompts/system-prompt.st           (the system prompt text)
└── frontend/
    ├── vite.config.ts                         (proxy /api -> http://localhost:8080)
    └── src/ api/chatApi.ts, api/sseParser.ts, components/ChatWindow.tsx, MessageBubble.tsx, Composer.tsx, App.tsx
```

# Step 1: Configuration (the editable config file)

Create `backend/src/main/resources/ai-config.properties`. A human edits this one file to change models or tuning. Every value reads an environment variable first and then falls back to a default, so production can override it without a rebuild. Write a one-line comment above every key in plain English.

```properties
# ===== AI provider: OpenRouter (OpenAI-compatible) =====
spring.ai.openai.api-key=${OPENROUTER_API_KEY:}
spring.ai.openai.base-url=${OPENROUTER_BASE_URL:https://openrouter.ai/api/v1}
# Request timeout and retries for every model call
spring.ai.openai.timeout=${AI_TIMEOUT:60s}
spring.ai.openai.max-retries=${AI_MAX_RETRIES:2}

# ===== Chat (text) model: any model id from https://openrouter.ai/models =====
spring.ai.openai.chat.options.model=${CHAT_MODEL:openai/gpt-4o-mini}
spring.ai.openai.chat.options.temperature=${CHAT_TEMPERATURE:0.3}
spring.ai.openai.chat.options.max-tokens=${CHAT_MAX_TOKENS:1024}

# ===== Conversation memory =====
app.chat.memory.max-messages=${CHAT_MEMORY_MAX_MESSAGES:20}
```

In `application.properties`:
- `spring.application.name=chatbot`
- `spring.config.import=classpath:ai-config.properties,optional:file:./.env[.properties],optional:file:../.env[.properties]` (the `.env` file at the repo root is loaded when you run from `backend/`).
- `server.port=${PORT:8080}`. Hosting platforms set `PORT`.
- `spring.mvc.async.request-timeout=90s`. It must be longer than the model timeout, or long answers are cut off.
- Do NOT put the API key in any file except `.env`.

Add a startup check (an `ApplicationRunner` or `@PostConstruct` in `AiConfig`). If `spring.ai.openai.api-key` is blank, fail startup with the message `OPENROUTER_API_KEY is not set. Copy .env.example to .env and add your key.` Never log the key or any part of it.

Check: `cd backend && mvn -q -B -DskipTests package` succeeds.

# Step 2: Backend chat service

- `AiConfig`: one `ChatClient` bean built from the auto-configured `ChatClient.Builder`. Set its default system prompt from `classpath:prompts/system-prompt.st`. Add one `ChatMemory` bean: `MessageWindowChatMemory.builder().maxMessages(<app.chat.memory.max-messages>).build()` (it uses the in-memory repository by default). Add `MessageChatMemoryAdvisor.builder(chatMemory).build()` as a default advisor.
- System prompt (`system-prompt.st`): "You are a friendly, concise, helpful assistant. Answer clearly and use Markdown (lists, code blocks) when it helps. If you are not sure, say so instead of guessing."
- `ChatService.stream(String conversationId, String message)` returns `Flux<ChatEvent>`. `ChatEvent` is a sealed interface with three records: `Token(String text)`, `Done()`, and `Error(String message, boolean retryable)`. Call `chatClient.prompt().user(message).advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId)).stream().content()`. Map each chunk to a `Token`, append one `Done` at the end, and turn any failure into exactly one `Error` event. The stream ends after `Done` or `Error`, never with an exception.
- `ChatService.clear(String conversationId)` calls `chatMemory.clear(conversationId)`.
- Error mapping (`ApiErrorMapper`): walk the exception cause chain. The OpenAI Java SDK throws exceptions in the package `com.openai.errors` (for example `RateLimitException`, `UnauthorizedException`, `NotFoundException`, `BadRequestException`, `InternalServerException`, `OpenAIIoException`; if a name does not compile, list the real ones with `jar tf` on the `openai-java-core` jar in `~/.m2`). Map them to friendly, safe messages:
  - 401/403 -> "The AI service rejected our credentials. Please contact the site owner." (retryable=false)
  - 404 or a model error -> "The configured AI model is not available. Check CHAT_MODEL in ai-config.properties." (retryable=false)
  - 429 -> "The AI service is busy right now. Please try again in a moment." (retryable=true)
  - 5xx, IO errors, and timeouts -> "The AI service is not responding. Please try again." (retryable=true)
  - anything else -> "Something went wrong. Please try again." (retryable=true)
  Log the exception class and HTTP status at WARN. Never log the request headers or the key.

# Step 3: HTTP API (exact contract, the frontend depends on it)

- `POST /api/chat`, `Content-Type: application/json`, body `{ "conversationId": "<uuid>", "message": "<text>" }`. Validate with Jakarta Validation: `conversationId` must match a UUID pattern; `message` must not be blank and has a max length of 4000. Bad input returns HTTP 400 with a ProblemDetail body (no stream).
  The response is `text/event-stream`. Every event has a name and a single-line JSON `data` payload:
  - `event: token` with `data: {"text":"..."}` (one or more)
  - then exactly one of these terminal events:
    - `event: done` with `data: {}`
    - `event: error` with `data: {"message":"...","retryable":true|false}`
  Serialize the payloads with the Jackson `ObjectMapper` bean. In Spring Boot 4 the package is `tools.jackson.databind`, not `com.fasterxml.jackson.databind`.
- `DELETE /api/chat/{conversationId}` returns 204 and clears that conversation's memory.
- `GET /api/health` returns `{"status":"ok"}`. It is used later by the hosting platform's health check.

# Step 4: Backend tests

- `ChatControllerTest`: use `@WebMvcTest(ChatController.class)` (Spring Boot 4 package `org.springframework.boot.webmvc.test.autoconfigure`; add the test dependency `spring-boot-starter-webmvc-test`), with `ChatService` replaced by `@MockitoBean` (`org.springframework.test.context.bean.override.mockito.MockitoBean`). Test: a valid request streams `token` events then `done` (use `asyncDispatch`); a blank message returns 400; the DELETE returns 204; the health endpoint returns ok.
- `ChatServiceTest`: mock the `ChatClient` chain or wrap it behind a tiny interface you can fake. Check that an error from the model becomes exactly one `Error` event with the mapped message, and that a normal reply ends with `Done`.
- `ApiErrorMapperTest`: one case per mapping rule above.
- `OpenRouterSmokeIT`: a live test. Skip it with `@EnabledIfEnvironmentVariable(named = "OPENROUTER_API_KEY", matches = ".+")`. It sends "Reply with the single word: pong" and asserts the reply contains "pong" (case-insensitive). Configure Maven Failsafe, or name it so `mvn test -Dtest=OpenRouterSmokeIT` runs it.

Check: `cd backend && mvn -q -B test` passes (the live test is skipped without a key).

# Step 5: Frontend

- `sseParser.ts`: a pure function or class that takes text chunks from `fetch` (`response.body.getReader()` + `TextDecoder`) and returns `{event, data}` objects. Handle these cases: events split across chunks, several events in one chunk, `\r\n` line endings, multi-line `data:` fields, and comment lines starting with `:`. Use `fetch` with POST. `EventSource` cannot send a POST body.
- `chatApi.ts`: `streamChat(conversationId, message, handlers, signal)` calls `onToken`, `onDone`, and `onError(message, retryable)`. If the HTTP status is not 2xx, or the network fails, call `onError` with a friendly message. Also `clearChat(conversationId)`. All URLs are relative (`/api/...`) so the same build works behind the Vite proxy and when served by the backend.
- UI:
  - A header with the app name and a "New chat" button. New chat calls DELETE, makes a new `crypto.randomUUID()`, and empties the list.
  - The message list: user bubbles on the right; assistant bubbles on the left rendered as Markdown.
  - It auto-scrolls while streaming.
  - The composer: a textarea where Enter sends and Shift+Enter adds a new line. Send is disabled while a reply is streaming or the input is blank.
  - A "Stop" button aborts the stream with an `AbortController`.
  - When an error arrives, show the message in a visible error banner. When `retryable` is true, include a "Retry" button that resends the last user message.
  - Show a typing indicator until the first token arrives.
  - Keep it accessible: the message list has `aria-live="polite"`; all buttons have labels; everything works with the keyboard alone.
  - Clean, modern styling with plain CSS (no UI framework needed). It must look good on mobile and desktop.
- `vite.config.ts`: dev server on port 5173 with a proxy `'/api' -> 'http://localhost:8080'`.
- Tests: `tests/sseParser.test.ts` covers all the parser cases above. `tests/ChatWindow.test.tsx` mocks `fetch` and checks that tokens appear in order, the error banner and Retry appear, and New chat empties the list.

Check: `cd frontend && npx tsc --noEmit && npm test -- --run && npm run build` all pass.

# Step 6: Run it end to end

1. Create `.env.example` with `OPENROUTER_API_KEY=your-openrouter-key-here`. If `.env` does not exist, ask the human to create it (`cp .env.example .env`) and paste their key into it themselves. Never ask them to paste the key into the chat, and never read `.env` aloud or print it.
2. Start the backend (`cd backend && mvn spring-boot:run`) and the frontend (`cd frontend && npm run dev`), each in the background.
3. Run `curl -N -X POST localhost:8080/api/chat -H 'Content-Type: application/json' -d '{"conversationId":"8f6b2c1e-1111-4222-8333-944455556666","message":"Say hello in five words"}'`. You must see `event: token` lines and then `event: done`.
4. Ask a follow-up in the same conversation ("What did I just ask you?") and confirm the reply refers to the first message. This proves memory works.
5. Write `README.md`: prerequisites, the setup with `.env`, how to run, how to test, and a section called "Changing models" that points to `ai-config.properties` and lists every key and its environment variable.

# Rules

- Keep the layers separate: the controller only does HTTP and SSE; the service does the AI work; the config holds models and keys.
- The API key never reaches the frontend, an API response, a log line, a test fixture, or a committed file. Before you finish, run `git grep -n "sk-or-" ; grep -rn "sk-or-" frontend/dist` and confirm both find nothing.
- If the same check fails 3 times in a row, stop. Report the command, the error, and your two best guesses. Do not delete or weaken tests to make them pass.

# Done when

- `mvn -q -B test` and `npm test -- --run && npm run build` are green.
- The browser at http://localhost:5173 streams answers, remembers context, starts a new chat, and shows a Retry banner when the backend is stopped.
- Changing `CHAT_MODEL` in `ai-config.properties` (or the environment) changes the model with no code change.
````

**Check before moving on:** open http://localhost:5173, ask two related questions, stop the backend and confirm the Retry banner appears, then commit.

---

## Prompt 2: Refactor into a RAG knowledge bot about Ruthran Raghavan

Run this in the same project after prompt 1 is committed. If you moved the profile files, edit the path in the first line of the prompt.

````text
SOURCE DOCUMENTS FOLDER: /Users/hnai/Desktop/caramel-ai-support-chat/prompts/generic/knowledge-base/
(It contains ruthran-raghavan-profile.md and ruthran-raghavan-profile.pdf: the same profile in two formats.)

This project is a working generic chatbot: React + TypeScript frontend, Spring Boot 4.1.1 + Spring AI 2.0.1 backend, OpenRouter through the Spring AI OpenAI starter, and SSE streaming. Read README.md, backend/pom.xml, backend/src/main/resources/ai-config.properties, and the chat service and controller before you change anything.

Your job is to refactor it from a general "helpful assistant" into a knowledge bot that answers questions about Ruthran Raghavan (Chief AI Scientist, HERE AND NOW AI) using retrieval-augmented generation (RAG) over his profile documents. Asking "Who is Ruthran?" must produce an accurate answer grounded in the profile. Asking something the profile does not cover must produce an honest "I don't have that information", never an invented answer.

Work through the steps in order. Every step ends with a check. Do not move on until it passes.

# The two pipelines you are building

INGESTION (runs at startup; idempotent):
  load files (Markdown reader + PDF reader) -> clean -> chunk (token splitter) -> embed (OpenRouter embedding model) -> store in PostgreSQL + pgvector

QUERY (every chat message):
  user question -> embed -> vector similarity search (top-K candidates, similarity threshold) -> remove near-duplicates -> re-rank with a re-ranking model (keep top-N) -> put the kept chunks into the prompt as context -> stream the LLM answer -> send the source names with the done event

# Fixed choices (do not substitute)

- Vector store: PostgreSQL 17 with the pgvector extension, through `org.springframework.ai:spring-ai-starter-vector-store-pgvector` (version from the existing Spring AI 2.0.1 BOM).
- Schema: owned by Flyway. Use `org.springframework.boot:spring-boot-starter-flyway` (the Spring Boot 4 starter name) plus `org.flywaydb:flyway-database-postgresql`, and set `spring.ai.vectorstore.pgvector.initialize-schema=false`.
- Readers: `org.springframework.ai:spring-ai-markdown-document-reader` (`org.springframework.ai.reader.markdown.MarkdownDocumentReader`) and `org.springframework.ai:spring-ai-pdf-document-reader` (`org.springframework.ai.reader.pdf.PagePdfDocumentReader`).
- Chunking: `org.springframework.ai.transformer.splitter.TokenTextSplitter` (in `spring-ai-commons`, already on the classpath), built with `TokenTextSplitter.builder().withChunkSize(n).withMinChunkSizeChars(m).withKeepSeparator(true).build()`.
- Retrieval: `org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever` (from `org.springframework.ai:spring-ai-rag`) with `topK` and `similarityThreshold` from config. Implement each post-retrieval step as `org.springframework.ai.rag.postretrieval.document.DocumentPostProcessor` (`List<Document> process(Query query, List<Document> documents)`).
- Embeddings: the OpenRouter embeddings endpoint (`POST https://openrouter.ai/api/v1/embeddings`), through the same OpenAI starter, which already auto-configures an `EmbeddingModel` that uses the shared base URL and key. Default model `openai/text-embedding-3-small`, 1536 dimensions.
- Re-ranking: the OpenRouter rerank endpoint, called with Spring's `RestClient` (Spring AI 2.0 has no reranker API):
  `POST https://openrouter.ai/api/v1/rerank`, header `Authorization: Bearer <OPENROUTER_API_KEY>`
  request  `{"model":"cohere/rerank-v3.5","query":"...","documents":["chunk text", ...],"top_n":4}`
  response `{"results":[{"index":0,"relevance_score":0.98,"document":{"text":"..."}}, ...]}`, sorted best first. `index` points into the `documents` array you sent.
- Tests that need a database use Testcontainers with the image `pgvector/pgvector:pg17` (`org.springframework.boot:spring-boot-testcontainers`, `org.testcontainers:testcontainers-postgresql`, `org.testcontainers:testcontainers-junit-jupiter`; versions come from the Spring Boot parent) and `@ServiceConnection`.

# Step 1: Config (extend the one editable file)

Append these sections to `backend/src/main/resources/ai-config.properties`, each with a plain-English comment line above every key. Every value reads an environment variable first and then falls back to a default.

```properties
# ===== Embedding model (OpenRouter) =====
spring.ai.openai.embedding.options.model=${EMBEDDING_MODEL:openai/text-embedding-3-small}
# MUST equal spring.ai.vectorstore.pgvector.dimensions AND the vector(N) column in V1__vector_store.sql.
# Changing the embedding model or its size means a new Flyway migration plus a full re-ingest.
spring.ai.openai.embedding.options.dimensions=${EMBEDDING_DIMENSIONS:1536}

# ===== Vector store (pgvector) =====
spring.ai.vectorstore.pgvector.dimensions=${EMBEDDING_DIMENSIONS:1536}
spring.ai.vectorstore.pgvector.distance-type=cosine-distance
spring.ai.vectorstore.pgvector.index-type=hnsw
spring.ai.vectorstore.pgvector.initialize-schema=false

# ===== Chunking =====
app.rag.chunk.size-tokens=${RAG_CHUNK_SIZE:350}
app.rag.chunk.min-chars=${RAG_CHUNK_MIN_CHARS:150}

# ===== Retrieval =====
# How many candidate chunks the vector search returns (K)
app.rag.retrieval.top-k=${RAG_TOP_K:12}
# Minimum cosine similarity (0..1) for a candidate to count
app.rag.retrieval.similarity-threshold=${RAG_SIMILARITY_THRESHOLD:0.25}

# ===== Re-ranking (OpenRouter rerank API) =====
app.rag.rerank.enabled=${RAG_RERANK_ENABLED:true}
app.rag.rerank.model=${RERANK_MODEL:cohere/rerank-v3.5}
app.rag.rerank.url=${RERANK_URL:https://openrouter.ai/api/v1/rerank}
# How many chunks survive re-ranking and go into the prompt (N)
app.rag.rerank.top-n=${RAG_RERANK_TOP_N:4}
# Drop re-ranked chunks scoring below this (0 = keep all top-n)
app.rag.rerank.min-score=${RAG_RERANK_MIN_SCORE:0.0}
app.rag.rerank.timeout=${RAG_RERANK_TIMEOUT:10s}

# ===== Knowledge base =====
app.rag.documents-location=${RAG_DOCUMENTS_LOCATION:classpath*:knowledge-base/*}
```

Bind every `app.rag.*` key to one `@ConfigurationProperties("app.rag") record RagProperties` with validation (`@Validated`; top-k 1..50, top-n 1..top-k, threshold 0..1).

Database settings go in `application.properties`, built from separate variables so any host can fill them in:
```properties
spring.datasource.url=jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5433}/${DB_NAME:knowledgebot}
spring.datasource.username=${DB_USER:knowledgebot}
spring.datasource.password=${DB_PASSWORD:knowledgebot}
```
Add a `compose.yaml` at the repo root with one service, `db`: image `pgvector/pgvector:pg17`, port `5433:5432`, database, user, and password all `knowledgebot`, plus a named volume. Document `docker compose up -d db` in the README.

Check: `docker compose up -d db` works and `mvn -q -B -DskipTests package` builds.

# Step 2: Schema (Flyway)

- `backend/src/main/resources/db/migration/V1__vector_store.sql`:
  `CREATE EXTENSION IF NOT EXISTS vector;`
  table `vector_store` (`id uuid PRIMARY KEY DEFAULT gen_random_uuid()`, `content text`, `metadata json`, `embedding vector(1536)`), plus
  `CREATE INDEX IF NOT EXISTS vector_store_embedding_idx ON vector_store USING hnsw (embedding vector_cosine_ops);`
- `V2__kb_document.sql`: table `kb_document` (`source text PRIMARY KEY`, `sha256 char(64) NOT NULL`, `chunk_count int NOT NULL`, `ingested_at timestamptz NOT NULL DEFAULT now()`). It records what has already been ingested.

Check: start the app against compose; `docker compose exec db psql -U knowledgebot -c '\dx'` lists `vector`.

# Step 3: Copy the documents into the app

Copy both files from SOURCE DOCUMENTS FOLDER into `backend/src/main/resources/knowledge-base/` (keep their names). They must sit on the classpath so they ship inside the jar and the Docker image. Load them with Spring's `ResourcePatternResolver` and the pattern from `app.rag.documents-location`. Never use `java.io.File` listing, which does not work inside a jar. Any `.md` or `.pdf` dropped into that folder later must be picked up with no code change.

# Step 4: Ingestion pipeline (`rag/ingest/`)

- `DocumentLoader`: picks the reader by file extension.
  - `.md`: `MarkdownDocumentReader` with `MarkdownDocumentReaderConfig.builder().withHorizontalRuleCreateDocument(true).withIncludeCodeBlock(true).withIncludeBlockquote(true)`. This splits on sections, which suits a profile.
  - `.pdf`: `PagePdfDocumentReader` with one document per page (`PdfDocumentReaderConfig.builder().withPagesPerDocument(1)`).
  - Any other extension is skipped with an INFO log.
  Set metadata on every document: `source` (the file name), `doc_type` (`markdown` or `pdf`), and, for PDFs, `page`.
- `TextCleaner`: collapses repeated whitespace, removes emoji and pictographic symbols, and drops chunks shorter than `min-chars` after cleaning.
- `Chunker`: `TokenTextSplitter` with chunk size `app.rag.chunk.size-tokens` and min chunk chars `app.rag.chunk.min-chars`. After splitting, add `chunk_index` to each chunk's metadata.
- `IngestionService.ingestAll()`: for each resource, compute the SHA-256 of its bytes.
  - If `kb_document` already has that `source` with the same hash, skip it and log "unchanged".
  - Otherwise delete that source's old chunks (`vectorStore.delete("source == '<file>'")`, the filter-expression form), add the new chunks (`vectorStore.add(chunks)`, which embeds them), and upsert the `kb_document` row.
  - Wrap each file in a try/catch, so one bad file is logged and the rest still ingest.
  - Log one summary line: files seen, ingested, skipped, chunks written, and milliseconds taken.
- Run `ingestAll()` once on `ApplicationReadyEvent`. Keep an `AtomicReference<KbStatus>` with the values `INGESTING`, `READY`, and `FAILED`, and expose it in `GET /api/health` as `{"status":"ok","knowledgeBase":"READY"}`.
- Add `POST /api/admin/reingest`, which runs `ingestAll()` again. It only works when `app.admin.enabled=${ADMIN_ENABLED:false}` is true; otherwise it returns 404.

Check: start the app twice. The first log shows both files ingested with a chunk count > 0; the second shows both files "unchanged". `SELECT metadata->>'source', count(*) FROM vector_store GROUP BY 1;` shows rows for both files.

# Step 5: Retrieval pipeline (`rag/retrieve/`)

- `KnowledgeRetriever.retrieve(String question): RetrievalResult(List<Document> chunks)`. Each step is a separate class:
  1. `VectorStoreDocumentRetriever.builder().vectorStore(vectorStore).topK(topK).similarityThreshold(threshold).build()` returns the candidates.
  2. `NearDuplicateFilter` (a DocumentPostProcessor): the Markdown and PDF copies of the same profile produce near-identical chunks. Drop a candidate when the Jaccard similarity of its lowercase word set with a chunk already kept is >= 0.8. Keep candidate order.
  3. `OpenRouterReranker` (a DocumentPostProcessor): if it is disabled or there are <= top-n candidates, return the first top-n. Otherwise call the rerank API (`RestClient` with connect timeout 5s and read timeout `app.rag.rerank.timeout`). Map `results[].index` back to the candidate list. Ignore any index out of range or repeated. Drop scores below `min-score`. Store `rerank_score` in each kept document's metadata. On ANY failure (timeout, 4xx/5xx, bad JSON), log a WARN with the status only and fall back to the first top-n candidates in vector order. Re-ranking must never break a chat.
- At DEBUG level, log each stage's size and the kept sources and scores. This makes K, threshold, and N easy to tune.

# Step 6: Answer generation (refactor ChatService)

- Replace the system prompt with `prompts/knowledge-bot-system-prompt.st`:
  - You are "Ask Ruthran", an assistant that answers questions about Ruthran Raghavan, Chief AI Scientist at HERE AND NOW AI.
  - Answer ONLY from the CONTEXT passages below. Refer to him in the third person.
  - If the context does not contain the answer, say: "I don't have that information in Ruthran's profile." You may suggest a related question the profile can answer.
  - Never invent dates, numbers, employers, clients, or contact details. Never guess personal data that is not in the context.
  - Politely decline unrelated requests (general trivia, coding help, and so on) and steer back to questions about Ruthran.
  - Keep answers concise and well structured in Markdown.
  - CONTEXT: {context}
- For every message: run `KnowledgeRetriever.retrieve(message)`, then format the kept chunks as `[1] (source: ruthran-raghavan-profile.md)\n<text>` blocks joined by blank lines, and pass them as the `context` template parameter (`.system(s -> s.text(template).param("context", context))`). If nothing is retrieved, pass `(no relevant passages found)`.
- Keep the multi-turn chat memory advisor from prompt 1, but store only the user's question and the assistant's answer in memory, never the retrieved context.
- Keep the SSE contract the same, with one addition: the `done` event now carries the unique source file names of the kept chunks: `event: done` / `data: {"sources":["ruthran-raghavan-profile.md"]}`. `token` and `error` are unchanged. Retrieval runs on a bounded-elastic scheduler (`Mono.fromCallable(...).subscribeOn(Schedulers.boundedElastic())`), not on the request thread. Retrieval failures (for example, the database is down) become the friendly retryable error "The knowledge base is not available right now. Please try again."

# Step 7: Frontend changes

- Rename the app in the UI and `<title>` to "Ask Ruthran".
- On an empty chat, show a welcome card with three clickable suggested questions: "Who is Ruthran Raghavan?", "What is he working on right now?", and "Which clients has he worked with?". Clicking one sends it.
- Under each finished assistant answer, show the `sources` from the `done` event as small chips ("Source: ruthran-raghavan-profile.md").
- Update the parser and component tests for the new `done` payload. An old `done` with `{}` must still work.

# Step 8: Tests

- Unit tests (no network, no Docker):
  - `TextCleanerTest`
  - `ChunkerTest` (chunk sizes and `chunk_index` metadata)
  - `NearDuplicateFilterTest`
  - `OpenRouterRerankerTest`: use `MockRestServiceServer`, or point `RestClient` at an in-test HTTP stub. Cover reordering by index, out-of-range indexes ignored, min-score filtering, and fallback to vector order on a 500 and on a timeout.
  - `ChatServiceTest`: the retrieved context reaches the prompt; `done` carries the sources; a retrieval failure becomes the friendly error.
- `IngestionServiceIT` (Testcontainers `pgvector/pgvector:pg17` + Flyway): use a fake `EmbeddingModel` registered as a `@Primary` test bean. Hash the words of the text into a fixed 1536-length vector and L2-normalise it, so the results are deterministic and need no network. Check: the first run ingests both files; the second run skips both; changing a file's content replaces its chunks; a similarity search for "Chief AI Scientist" returns a chunk from the profile.
- `KnowledgeBotLiveIT`: skip it unless `OPENROUTER_API_KEY` is set. It needs Docker for the database. Ask these questions and assert on the full streamed answer (case-insensitive):
  - "Who is Ruthran Raghavan?" contains "Chief AI Scientist" and "HERE AND NOW AI"
  - "Where is Ruthran the Head of Artificial Intelligence?" contains "Tellestia"
  - "Which BFSI clients has he worked with?" contains at least two of: Canara Bank, Bajaj Life, Bajaj General, NPCI
  - "What is Ruthran's date of birth?" contains "don't have" (the profile does not contain it)
  - "What is the capital of France?" does not answer "Paris" as a fact, and steers back to Ruthran
  Write each question, the answer, the retrieved sources, and the rerank scores to `backend/target/rag-eval/report.md`, so a human can review them.

Check: `mvn -q -B test` passes (the live test is skipped without a key). With a key: `mvn -B test -Dtest=KnowledgeBotLiveIT` passes.

# Step 9: Run it and update the docs

1. `docker compose up -d db`, start the backend and the frontend, and ask "Who is Ruthran?" in the browser. The answer must describe Ruthran Raghavan correctly, and the source chip must appear.
2. Update README.md:
   - Draw both pipelines as an ASCII diagram.
   - Explain what K, the similarity threshold, top-N, and min-score each do, and how to tune them.
   - Explain how to add a new document (drop it in `backend/src/main/resources/knowledge-base/` and restart; unchanged files are skipped).
   - Explain how to change the chat, embedding, and re-rank models in `ai-config.properties`, including the dimension warning.

# Rules

- The OpenRouter key stays in `.env` / environment only. It never goes into a file you commit, a log, an API response, or the frontend bundle. Confirm `git grep -n "sk-or-"` finds nothing.
- Do not remove features from prompt 1 (streaming, memory, New chat, Retry, Stop).
- If the same check fails 3 times in a row, stop. Report the command, the error, and two hypotheses. Do not delete or weaken tests.
````

**Check before moving on:** run `docker compose up -d db`, start both apps, and ask "Who is Ruthran?". You should get a grounded answer with a source chip. Then run `mvn -B test -Dtest=KnowledgeBotLiveIT` with your key in `.env` and read `backend/target/rag-eval/report.md`. Commit.

---

## Prompt 3: Deploy to Render (free tier) with the Render MCP server

Run this in the same project after prompt 2 is committed. Before you paste it, do these one-time steps yourself:

1. Create a Render account at https://dashboard.render.com and connect your GitHub account to it (Account settings, then Git providers).
2. Create a Render API key (Account settings, then API Keys) and export it in the terminal you start the agent from: `export RENDER_API_KEY=rnd_...`. Do not paste it into the chat.
3. Keep your OpenRouter key handy. You will type it into Render's dashboard once, when the agent asks.

````text
Deploy this full-stack app (Spring Boot + Spring AI backend, React + Vite frontend, PostgreSQL + pgvector knowledge base) to Render on the FREE tier, using the Render MCP server. Read README.md, compose.yaml, backend/pom.xml, backend/src/main/resources/application.properties, and backend/src/main/resources/ai-config.properties first.

This prompt is resumable. Start with the "State check", skip every phase that is already done, and continue from the first phase that is not.

# Target architecture (do not change it)

- ONE Render web service, runtime Docker, plan FREE. A multi-stage Dockerfile builds the React app and the Spring Boot jar. Spring Boot serves the built React files as static content and also serves `/api/**`. Frontend and backend share one origin, so there is no CORS and no API URL to configure.
- ONE Render Postgres database, plan FREE, PostgreSQL 17, in the SAME region as the web service. The app's Flyway migration runs `CREATE EXTENSION IF NOT EXISTS vector` (Render supports pgvector).
- Both are declared in a `render.yaml` Blueprint at the repo root. The Blueprint is the ONLY way to get a free web service through automation: the MCP tool `create_web_service` cannot create free instances. Its plan list starts at the paid "starter".

# Hard rules

1. Never create or upgrade anything to a paid plan. Do NOT call `create_web_service` or `create_postgres`. Resources are created only from the Blueprint, which says `plan: free`. If a tool or a plan output shows any paid plan, stop and tell the human.
2. Secrets: never print, echo, log, commit, or put into render.yaml the values of OPENROUTER_API_KEY, RENDER_API_KEY, or database passwords. Never call `update_environment_variables`: it replaces the WHOLE variable list and would put secrets into this conversation. The human enters OPENROUTER_API_KEY in Render's dashboard.
3. Do not commit `.env`. Before every commit, `git ls-files | grep -E '(^|/)\.env$'` must print nothing, and `git grep -n "sk-or-"` must print nothing.
4. If the same check or deploy fails 3 times in a row, stop. Report the command or deploy id, the key log lines, and two hypotheses.
5. Only ask the human at the checkpoints marked HUMAN below. Otherwise keep going.

# State check (always run first; report it as a short table)

- A. Render MCP tools available? Try the Render MCP tool `list_workspaces`.
- B. Is the app code deployable? `Dockerfile`, `.dockerignore`, `render.yaml`, and `SpaForwardController.java` exist.
- C. Is the code pushed? `git remote -v` shows a GitHub remote, and `git status` is clean and not ahead of the remote.
- D. Do the Render resources exist? (Only if A is yes.) `list_services` shows a service named `ask-ruthran`, and `list_postgres_instances` shows `ask-ruthran-db`.
- E. Is it live and verified? (See phase 6.)

# Phase 1: Install the Render MCP server (skip it if state A is yes)

1. Check the API key is present without printing it: `test -n "$RENDER_API_KEY" && echo set || echo missing`.
   HUMAN, if missing: "Create a Render API key at https://dashboard.render.com/u/settings#api-keys, run `export RENDER_API_KEY=<key>` in the terminal, restart me from that terminal, and paste this prompt again."
2. Register the hosted Render MCP server (Streamable HTTP, URL `https://mcp.render.com/mcp`, header `Authorization: Bearer <key>`):
   - Claude Code: run `claude mcp add --transport http render https://mcp.render.com/mcp --header "Authorization: Bearer ${RENDER_API_KEY}"`. Let the shell expand the variable; do not type the key yourself.
   - Other agents (Cursor, VS Code, Windsurf, and others): add this server entry to the agent's MCP config file, keeping the key in the environment variable:
     `{"mcpServers":{"render":{"url":"https://mcp.render.com/mcp","headers":{"Authorization":"Bearer ${RENDER_API_KEY}"}}}}`
3. MCP servers load at session start. HUMAN: "The Render MCP server is installed. Restart this agent session in the same folder and paste this prompt again." Then STOP this run.

# Phase 2: Make the app deployable (skip it if state B is yes; still run its checks)

1. `backend/src/main/java/.../web/SpaForwardController.java`: forward `GET` requests that do not start with `/api` and have no file extension to `/index.html`, so a browser refresh works. Example mapping: `@GetMapping(value = {"/", "/{path:^(?!api$)[^\\.]*}"})` returning `"forward:/index.html"`.
2. `application.properties`: confirm `server.port=${PORT:8080}` (Render sets PORT). Add `server.forward-headers-strategy=framework`, because Render sits behind a proxy. Add `spring.mvc.async.request-timeout=90s` if it is missing.
3. `/api/health` must return 200 quickly, even while the knowledge base is still ingesting. Render uses it as the health check.
4. `Dockerfile` at the repo root, multi-stage:
   - Stage `web`: `node:22-alpine`, `WORKDIR /web`, copy `frontend/package*.json`, `npm ci`, copy `frontend/`, `npm run build` (output: `/web/dist`).
   - Stage `build`: `maven:3.9-eclipse-temurin-21`, `WORKDIR /app`, copy `backend/pom.xml`, `mvn -q -B dependency:go-offline`, copy `backend/src`, copy `--from=web /web/dist` to `src/main/resources/static/`, then `mvn -q -B -DskipTests package`. The tests already ran locally; they need Docker, which is not available inside a Docker build.
   - Stage `run`: `eclipse-temurin:21-jre-alpine`. Add a non-root user. Copy the jar as `app.jar`. Set `EXPOSE 8080`.
     `ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1 -XX:+ExitOnOutOfMemoryError"`. The free plan has 512 MB of RAM.
     `ENTRYPOINT ["java","-jar","/app/app.jar"]`
5. `.dockerignore`: `.git`, `**/node_modules`, `**/target`, `**/dist`, `.env`, `.env.*`, `*.log`, `.idea`, `.vscode`.
6. `render.yaml` (Blueprint) at the repo root:
   ```yaml
   services:
     - type: web
       name: ask-ruthran
       runtime: docker
       plan: free
       region: singapore
       dockerfilePath: ./Dockerfile
       dockerContext: .
       healthCheckPath: /api/health
       autoDeploy: true
       envVars:
         - key: OPENROUTER_API_KEY
           sync: false
         - key: DB_HOST
           fromDatabase: { name: ask-ruthran-db, property: host }
         - key: DB_PORT
           fromDatabase: { name: ask-ruthran-db, property: port }
         - key: DB_NAME
           fromDatabase: { name: ask-ruthran-db, property: database }
         - key: DB_USER
           fromDatabase: { name: ask-ruthran-db, property: user }
         - key: DB_PASSWORD
           fromDatabase: { name: ask-ruthran-db, property: password }
   databases:
     - name: ask-ruthran-db
       plan: free
       region: singapore
       postgresMajorVersion: "17"
       databaseName: knowledgebot
       user: knowledgebot
       ipAllowList: []
   ```
   `ipAllowList: []` means only Render's private network can reach the database. Model names are NOT set here: they come from `ai-config.properties` defaults and can be overridden later in the dashboard (CHAT_MODEL, EMBEDDING_MODEL, RERANK_MODEL, and so on).
7. Local checks (all must pass):
   - `cd backend && mvn -q -B test` and `cd frontend && npm test -- --run && npm run build`.
   - `docker build -t ask-ruthran:local .`
   - Start the local database (`docker compose up -d db`) and run the image with Render's memory limit:
     `docker run --rm -d --name ask-ruthran-local --memory=512m -p 8080:8080 --env-file .env -e DB_HOST=host.docker.internal -e DB_PORT=5433 -e DB_NAME=knowledgebot -e DB_USER=knowledgebot -e DB_PASSWORD=knowledgebot ask-ruthran:local`
   - Within 120 s, `curl -s localhost:8080/api/health` returns `"status":"ok"`, and `curl -s localhost:8080/` returns the HTML page that contains the React root div.
   - `curl -N -s -X POST localhost:8080/api/chat -H 'Content-Type: application/json' -d '{"conversationId":"8f6b2c1e-1111-4222-8333-944455556666","message":"Who is Ruthran Raghavan?"}'` streams `event: token` lines that mention "Chief AI Scientist", then `event: done`.
   - `docker stats --no-stream ask-ruthran-local` shows memory under 512 MiB. Then `docker stop ask-ruthran-local`.
   - If the container is killed for memory, lower `MaxRAMPercentage` to 60 and try again.

# Phase 3: Push to GitHub (skip it if state C is yes)

- Run the rule-3 secret checks, then commit: `git add -A && git commit -m "Deploy: Dockerfile, render.yaml, SPA forwarding"`.
- If there is no GitHub remote, HUMAN: ask for the repository name and whether it should be public or private. Then run `gh repo create <name> --<visibility> --source . --push`. If `gh` is missing or not logged in, ask the human to run `gh auth login`.
- Otherwise run `git push`. Note the repository's HTTPS URL and the default branch.

# Phase 4: Create the Render resources from the Blueprint (skip it if state D is yes)

1. `list_workspaces`. If there is exactly one, use it. If there are several, HUMAN: ask which one. Pass that `workspaceId` on later calls if the tools accept it.
2. Look at the Render MCP tool list. If Blueprint tools exist (`create_blueprint`, `plan_blueprint`, `approve_blueprint`):
   a. `create_blueprint` for the GitHub repo URL and default branch (read the tool's schema for the exact parameters).
   b. `plan_blueprint` and read the plan. It must create exactly: web service `ask-ruthran` (docker, free) and Postgres `ask-ruthran-db` (free). If the plan has errors, any paid plan, or no changes, do NOT approve: fix `render.yaml`, push, and plan again.
   c. `approve_blueprint`.
3. If the Blueprint tools are missing or fail twice, use the dashboard. HUMAN: "Please open https://dashboard.render.com/blueprints, click 'New Blueprint Instance', pick this repository, enter your OpenRouter key in the OPENROUTER_API_KEY field when asked, and click 'Apply'. Tell me when it is done." Wait for the reply.
4. Confirm with `list_services` and `list_postgres_instances` that both resources exist and both show the free plan.

# Phase 5: Set the secret and watch the deploy

1. HUMAN (skip if they already entered the key in step 4.3): "Open the `ask-ruthran` service in the Render dashboard, go to Environment, set OPENROUTER_API_KEY to your OpenRouter key, and choose 'Save, rebuild, and deploy'. Do not paste the key here. Tell me when it is saved."
2. Watch the deploy: call `list_deploys` for `ask-ruthran` and then `get_deploy` on the newest one about every 30 seconds, for up to 20 minutes (a first free-tier Docker build can take 10 minutes or more). Report each status change in one line.
3. If the deploy fails: read the last 200 lines from `list_logs` for the service, find the first real error, fix it in the code, re-run the Phase 2 local checks, commit, and push (autoDeploy starts a new deploy). Use `trigger_deploy` only if no deploy started within 2 minutes of the push. Common causes:
   - "OPENROUTER_API_KEY is not set": the key is missing; repeat step 1.
   - Connection refused to the database: the web service and the database are in different regions, or a DB_* variable is wrong.
   - `extension "vector" is not available`: confirm the database is PostgreSQL 17.
   - OutOfMemoryError or the instance restarts again and again: lower MaxRAMPercentage.
   - Health check timeout: `/api/health` must not wait for ingestion.

# Phase 6: Verify the live app (state E)

Let `URL` be the service's public `https://...onrender.com` URL from `get_service`.
1. `curl -s $URL/api/health` returns `"status":"ok"`. The first request after idle can take about a minute, because free instances sleep; retry for up to 3 minutes. Wait until `knowledgeBase` is `READY`.
2. `query_render_postgres` (read-only): `SELECT extname FROM pg_extension WHERE extname='vector';` returns one row, and `SELECT metadata->>'source' AS source, count(*) FROM vector_store GROUP BY 1;` shows chunks for both profile files.
3. `curl -N -s -X POST $URL/api/chat -H 'Content-Type: application/json' -d '{"conversationId":"8f6b2c1e-1111-4222-8333-944455556666","message":"Who is Ruthran Raghavan?"}'` streams token events that mention "Chief AI Scientist" and "HERE AND NOW AI", then a `done` event with sources.
4. `curl -N -s -X POST $URL/api/chat ...` with "What is Ruthran's date of birth?" answers that the profile does not contain it.
5. `curl -s $URL/` returns the React HTML, and the JavaScript bundle it references does not contain "sk-or-" (download the bundle and grep it).
6. `list_logs` for the last 10 minutes shows no ERROR lines and no key material.

# Final report to the human

Give a short summary with:
- The live URL.
- What was created: the service name, the database name, the region, and that both are on the free plan.
- The verification results from Phase 6, with one line each.
- Free-tier facts to know:
  - The web service sleeps after 15 minutes without traffic, and the first request then takes about 1 minute.
  - Free instance hours are 750 per workspace per month.
  - The free Postgres database expires 30 days after it was created, with a 14-day grace period to upgrade before Render deletes it. Give the actual expiry date based on today's date.
- How to redeploy (`git push`), how to change models (Render dashboard, then Environment: CHAT_MODEL, EMBEDDING_MODEL, RERANK_MODEL; changing the embedding model needs a new migration and a re-ingest), and how to add documents (commit them to `backend/src/main/resources/knowledge-base/` and push).
````

**Check:** the agent's final report includes a working `https://ask-ruthran....onrender.com` URL. Open it, ask "Who is Ruthran?", and confirm the answer and its source chip. Put a reminder in your calendar for the free database's 30-day expiry.
