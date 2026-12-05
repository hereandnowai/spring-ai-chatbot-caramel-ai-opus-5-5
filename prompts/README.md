# Prompt pack: taking the Caramel AI support chat to industry standard with Haiku 5.5

This folder holds paste-ready prompts for GitHub Spec Kit. You run them in Claude Code inside this repository. It has two sub-folders:

| Folder | What is in it |
|---|---|
| [`speckit/`](speckit/) | The course prompts for the Caramel AI chat: five features, each with five Spec Kit prompts in a fixed order |
| [`generic/`](generic/) | Three standalone prompts that are not tied to Caramel AI: build a Spring AI chatbot on OpenRouter, turn it into a RAG knowledge bot, and deploy it to Render's free tier |

## The course prompts (`speckit/`)

Each file has five prompts in a fixed order:

1. **Constitution** (`/speckit-constitution`): amend the project rules so the feature is allowed and governed.
2. **Specify** (`/speckit-specify`): write *what* and *why* (user stories, requirements, success criteria).
3. **Plan** (`/speckit-plan`): write *how* (architecture, verified library facts, data model, contracts, test strategy).
4. **Tasks** (`/speckit-tasks`): break the plan into small, ordered, verifiable tasks.
5. **Implement** (`/speckit-implement`): build one phase at a time, and mark each task `[X]` as soon as its check passes.

| Order | File | Feature folder | Git branch |
|---|---|---|---|
| 1 | [01-ui-thinking-and-answer-bubbles.md](speckit/01-ui-thinking-and-answer-bubbles.md) | `specs/003-thinking-answer-bubbles` | `003-thinking-answer-bubbles` |
| 2 | [02-authentication-sign-up-sign-in.md](speckit/02-authentication-sign-up-sign-in.md) | `specs/002-user-auth` (refreshed) | `002-user-auth` |
| 3 | [03-database-conversation-history.md](speckit/03-database-conversation-history.md) | `specs/004-conversation-history` | `004-conversation-history` |
| 4 | [04-rag-knowledge-base.md](speckit/04-rag-knowledge-base.md) | `specs/005-rag-knowledge-base` | `005-rag-knowledge-base` |
| 5 | [05-answer-quality-and-reliability.md](speckit/05-answer-quality-and-reliability.md) | `specs/006-answer-quality` | `006-answer-quality` |

Run the features in this order. Each one builds on the one before: thinking events, then users, then stored conversations, then retrieval, then quality gates over all of it.

## The generic prompts (`generic/`)

[springai-chatbot-rag-render-prompts.md](generic/springai-chatbot-rag-render-prompts.md) has three paste-ready prompts. Run them in order in a new, empty project:

1. **Generic chatbot**: React + TypeScript frontend, Spring Boot + Spring AI backend, OpenRouter for the model, and an editable `ai-config.properties` for model names.
2. **RAG knowledge bot**: refactors the chatbot to answer questions about Ruthran Raghavan from [`generic/knowledge-base/`](generic/knowledge-base/) (the profile as Markdown and PDF). It adds chunking, OpenRouter embeddings, pgvector, top-K retrieval, and OpenRouter re-ranking.
3. **Render deploy**: installs the Render MCP server and deploys one free Docker web service plus a free Postgres database through a `render.yaml` Blueprint.

## The model budget: 99% Haiku 5.5, 1% Sonnet 5.5

- Start every session with `/model haiku` and check with `/status` that Haiku 5.5 is active. Every prompt in this pack is written for Haiku.
- Sonnet 5.5 is used for **exactly one command** in the course: the `/speckit-analyze` checkpoint in [`speckit/04-rag-knowledge-base.md`](speckit/04-rag-knowledge-base.md) (RAG). RAG is the feature where a cross-artifact mistake costs the most, and a read-only analysis is the cheapest place to spend the stronger model. Switch with `/model sonnet`, run that one command, then switch back with `/model haiku` before you do anything else.
- Nothing else uses Sonnet, including debugging. When Haiku gets stuck, the stop rule below hands the problem back to the student instead of escalating the model.

## Why these prompts work with a small model

Haiku does well when the prompt removes guesswork. Each prompt does that in four ways:

- **Exact names.** File paths, class names, property keys, SSE event names, table names and feature folders are given, not left to invention.
- **Verified facts.** Library facts in the plan prompts were checked against the Spring AI 2.0.1 and Spring Boot 4.1.1 jars in the local Maven cache. Where something could not be checked (for example, whether Gemma returns thought parts), the prompt turns it into an explicit research spike with a fallback.
- **Small steps with a check each.** Every task must name a command that proves it is done. A task is marked `[X]` only after that command passes.
- **A stop rule.** If the same check fails three times, Haiku stops and reports. It must not rewrite unrelated code or weaken tests.

## One-time setup

1. Tools: JDK 21, Maven, Node 22, and **Docker Desktop running** (from feature 2 on, PostgreSQL runs in Docker Compose and the tests use Testcontainers).
2. `cp .env.example .env` and set `GOOGLE_API_KEY`. Never paste the key into a prompt.
3. Install the two Spring AI skills from [`../spring-ai-skills/`](../spring-ai-skills/) so Haiku can load them:
   - From GitHub (published in [hereandnowai/agent-skills](https://github.com/hereandnowai/agent-skills)): `npx skills add hereandnowai/agent-skills --skill spring-ai` and `npx skills add hereandnowai/agent-skills --skill spring-ai-rag`
   - From this folder, today: `mkdir -p .claude/skills && cp -R spring-ai-skills/skills/spring-ai spring-ai-skills/skills/spring-ai-rag .claude/skills/`
4. Check the baseline is green before you change anything: `cd backend && mvn -q -B test`, then `cd ../frontend && npm ci && npm test`.

## Session hygiene (this matters more with a small model)

- **One prompt per session.** Run `/clear` before each Spec Kit step. Spec Kit keeps its state on disk (`.specify/feature.json`, `spec.md`, `plan.md`, `tasks.md`), so nothing is lost and Haiku works with a small, focused context.
- **One phase per implement session.** The implement prompt takes a phase number. Run Phase 1, `/clear`, run Phase 2, and so on.
- **Commit after every green phase** (`git add -A && git commit -m "003: phase 2"`). If a phase goes wrong, `git restore` takes you back to a known-good state.
- **Read the artifact before the next step.** Spend two minutes on `spec.md` before planning and on `tasks.md` before implementing. Haiku follows what is written. If the spec is wrong, the code will be too.
- **Answer clarification questions.** When `/speckit-specify` asks up to 3 questions, answer them. The prompts already decide most things, so the questions should be rare.

## The stop rule (also inside every implement prompt)

> If the same verification fails 3 times in a row, stop. Leave the task unchecked and report the command, the error, and two hypotheses. Do not delete, skip, or weaken tests. Do not edit files outside the task's scope.

When a student sees this report, the teaching moment is to read the error together, fix the plan or the task text if it was wrong, and re-run the implement prompt for that phase.

## What "done" means for each feature

Each prompt file ends with a **Done when** checklist. Use it as the grading rubric. Every feature also has to leave these green:

- `cd backend && mvn -q -B test`
- `cd frontend && npm test && npm run build && npm run verify:no-secrets`
- every task in that feature's `tasks.md` marked `[X]`
- `CLAUDE.md`, the PRD files and the contracts updated to match the code
