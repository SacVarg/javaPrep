# Architecture

## Overview

Backend Interview Academy is a modular monolith backend with a decoupled SPA frontend.

```
Browser (React SPA)
   │  JWT Bearer, JSON over HTTPS
   ▼
Spring Boot 3.3 / Java 21
   ├─ Security filter chain (JWT, rate limiting, CORS)
   ├─ REST controllers (auth, curriculum, practice, revision, roadmaps, AI, resources, admin)
   ├─ Domain services (transaction boundaries, validation, ownership checks)
   ├─ JPA/Hibernate (ddl-auto=validate) + Flyway migrations
   ├─ Optional OpenAI-compatible AI client (outbound HTTPS, env-based key)
   └─ Shared code-execution proxy (HTTPS + bearer to sandbox runner, never in-process execution)
   │
   ├──────────────────────────────► PostgreSQL 17
   └──────(only when enabled)─────► Isolated sandbox runner (sandbox/, private network)
```

The backend follows a package-by-feature structure under `com.academy`:

| Package | Responsibility |
| --- | --- |
| `auth` | Login (email or username), JWT issue/parse, password change, rate limits; public registration endpoint guarded and disabled by default |
| `user` | Profile, preferences, bookmarks, personal notes, entity title resolution |
| `question` | Subjects, topics, subtopics, questions, answers, follow-ups, relations, search; deterministic cleanup preview/apply/restore/reverse/audit, answer-section consolidation preview/apply/rollback/audit and shared similarity/taxonomy preflight |
| `coding` | Coding problems, test cases, attempts, SQL exercises, sample-case and custom-stdin Run Code endpoint and method-skeleton harnesses (`CodingHarness`) |
| `playground` | Coding Playground exercises/samples, input validation, expected-output comparison, shared `CodeExecutionService` proxy and `SandboxRunnerClient` (UI embedded as a tab in Coding Practice; API retained) |
| `systemdesign` | HLD/LLD design problems |
| `scenario` | Production troubleshooting scenarios |
| `learning` | Progress tracking, revision scheduling (SM-2), roadmaps and tasks |
| `revision` | Revision queue/calendar/stats and review endpoint |
| `interview` | Mock interview sessions, question selection, rule-based/AI evaluation |
| `ai` | Provider configuration, OpenAI-compatible client, quota/usage tracking |
| `resource` | Curated resources, SSRF-safe URL ingestion, deterministic Q&A extraction/dedupe/classification, review/publish jobs |
| `dashboard` / `analytics` | Readiness score, streaks, recommendations, charts |
| `search` | Cross-entity search |
| `common` | Error envelope, pagination, enums, JSON helpers, audit log |
| `configuration` | Properties, security config, bootstrap accounts, DB URL normalization |
| `seed` | Idempotent YAML content seeding |

## Security model

- **Authentication:** email or admin-created username + password, BCrypt(10), JWT HS256 with a minimum 32-byte secret. Stateless sessions. Public self-registration is disabled by default (`APP_REGISTRATION_ENABLED=false`); `ADMIN` users create username/password accounts, activate/deactivate them, reset passwords and delete them via admin-only endpoints. No secrets are hardcoded: the `prod` profile fails fast if `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `APP_JWT_SECRET` or `APP_CORS_ALLOWED_ORIGINS` are missing. `local` has explicit development-only fallbacks.
- **Authorization:** user-owned data (progress, notes, bookmarks, attempts, interviews, roadmaps) is always scoped by `userId`; admin endpoints use `@PreAuthorize("hasRole('ADMIN')")` plus URL-level rules.
- **Rate limiting:** in-process sliding window on auth endpoints (`APP_AUTH_RATE_LIMIT_PER_MINUTE`, default 30/min/IP) and admin ingestion (10/min/IP). AI has a per-user daily request quota persisted in `ai_usage`.
- **Input validation:** Jakarta Bean Validation on request DTOs; JSON columns are parsed with bounded structured helpers; error responses never include stack traces (`server.error.include-stacktrace=never`).
- **Audit:** security-relevant actions (auth, admin, AI config, ingestion, mock interview completion, question cleanup, answer consolidation apply/rollback, archive, restore and run reversal) append to `audit_logs`; audit failures are logged and never break the business transaction.
- **CORS:** explicit allowed origins list from configuration.

## SSRF-safe resource ingestion

`ResourceIngestionService.ingestUrl` runs synchronous, admin-only ingestion with layered defenses:

1. URL must be `http`/`https`, no userinfo, length bounded, host not in a blocked list (localhost, metadata hosts, `.local`, `.internal`, etc.).
2. Port restricted to 80/443.
3. DNS resolution validates every returned address is public (rejects loopback, private, link-local, CGNAT 100.64/10, multicast, ULA, IPv6 loopback/link-local). Trailing-dot hostnames and IPv6 brackets normalized.
4. Manual redirect handling (max 3 hops); every redirect target is re-validated through the same checks, not just the initial URL.
5. `robots.txt` fetched (64 KB cap) and matched for the target path with Allow/Disallow longest-prefix handling.
6. Content-Type allowlist (`text/html`, `application/xhtml+xml`, `text/plain`); response body capped at 2 MB (`APP_INGESTION_MAX_BYTES`); connect/request timeouts. If a public site blocks direct server fetches or returns a bot-protection challenge, a generic reader fallback is tried (for example a translation proxy derived from the public hostname); redirects/SSRF checks are re-validated on every hop and the original source URL is preserved on the resource and job.
7. Extracts existing Q&A pairs deterministically with Jsoup from common layouts (schema.org FAQ JSON-LD/microdata, `details/summary`, question headings, accordion/FAQ classes, tables, definition lists, bold Q&A and plain Q/A text). Metadata comes from Open Graph/Twitter/meta tags and readable content preserves headings, lists and code blocks including Medium-style `<br>` line breaks inside `<pre>`. Subject/topic detection and title/tag normalization run without AI; extracted pairs are deduplicated against the existing question bank and within the page. Exact normalized-title duplicates are skipped; near-similar pairs are saved as `DRAFT` questions with `similarity_warning` metadata so admins can explicitly keep them as distinct during review instead of losing valid content.
8. A limited readable excerpt, metadata, summary and attribution are saved as a `DRAFT` resource, and extracted pairs become `DRAFT` questions linked to the resource/job with the original source URL in their references. Admins review/edit/approve/publish; published questions appear in the matching subject/topic learning sections. If no Q&A can be extracted, the job is marked `FAILED` with a specific error (never a false success).
9. Ingestion is not wrapped in a single long transaction, so failed job records persist even when the fetch/extraction fails.

## Deterministic question cleanup and similarity preflight

Question-bank cleanup is admin-only, persistent and fully deterministic — no AI or external API calls:

- `QuestionTextNormalizer` produces canonical keys from normalized titles and question/answer text (case, punctuation, whitespace, HTML/code-fence noise folded).
- `QuestionSimilarityAnalyzer` groups questions by exact normalized title/content keys and detects near-duplicates only when combined title+answer evidence is strong (token Jaccard and TF-IDF cosine plus length/structure checks). Shared keywords alone never mark questions as duplicates, and conceptually distinct questions remain separate. The resumable job compares the exact same pair sequence as `compareAll` through paged `prepareCorpus`/`compareNext` helpers, with no change to deterministic rules.
- `QuestionTaxonomyClassifier` scores title, answers and tags against the seeded subject/topic taxonomy. Only confident, high-evidence classifications produce a recommended category change; weak or ambiguous matches return `NEEDS_REVIEW` and are never guessed or auto-changed.
- `POST /api/admin/question-bank/cleanup/jobs` creates (or returns) a persistent background job and returns immediately. A scheduled worker (`QuestionCleanupJobWorker` + `QuestionCleanupJobProcessor`) claims one active job using a database lease, then advances bounded batches per tick and commits a checkpoint after each batch:
  - Analysis snapshots active questions into `question_cleanup_job_items` with a cursor, compares bounded pair ranges into `question_cleanup_job_pairs`, and finalizes the saved preview/fingerprint. Re-running after a crash continues from the persisted cursor/compare indices.
  - Apply writes `question_cleanup_job_operations` (`ARCHIVE`/`CATEGORY`) once from the confirmed preview and processes pending operations in batches, marking each row `DONE`/`SKIPPED` in the same transaction as the question update, audit record and run change list. Replays are idempotent and never archive/update twice.
- `GET .../jobs/latest` and `GET .../jobs/{id}` expose live status/phase/progress/totals and the saved plan so browser refreshes restore state. `POST .../jobs/{id}/resume` resumes a `FAILED` or `INTERRUPTED` job from its checkpoint.
- A partial unique index and atomic lease claim prevent concurrent cleanup jobs; on restart/outage, jobs with expired leases become `INTERRUPTED` with `auto_resume` and resume from saved progress. Failure messages are stored sanitized (passwords/tokens/connection URLs redacted) and logged without secrets.
- `POST .../jobs/{id}/apply` (and legacy `.../apply`) requires the preview fingerprint (400 when missing, 409 when the bank changed), retains the most complete question per duplicate group, soft-archives duplicates (never deletes) with answers/code/references/metadata intact, applies confident category corrections, leaves `Needs Review` items untouched, and persists a `question_cleanup_runs` record plus audit log entries. Re-applying an already completed/already-clean plan is a no-op.
- Every archived question can be restored individually; an applied run can be reversed to restore still-archived questions and revert category changes still in the state applied by that run. Manual changes made after the run are skipped and reported.
- `QuestionPreflightService` reuses the same normalizer, analyzer and classifier for admin create/edit (`/api/admin/questions/check-similarity`, create and update). Matches produce warnings and a required explicit `acknowledgeSimilar=true` before saving a flagged question as distinct; category suggestions are offered but admins decide.
- Archived questions are excluded from every learner query (lists, search, detail, review, mock, roadmap, dashboard) and from admin review lists and duplicate detection.

### Answer-section consolidation

Admin-only consolidation removes essentially duplicate content between the three answer formats (`QUICK` / Interview-ready, `DETAILED` / Detailed technical explanation, `REAL_WORLD` / Real-world answer) on existing database questions without discarding unique detail or code:

- `AnswerConsolidator` is deterministic (no AI). It detects sections that are identical or duplicates of a stronger section, preserves fenced code and genuinely distinct content/details, and removes only redundant text. Distinct seeded answers are left untouched.
- `GET /api/admin/question-bank/answer-consolidation/preview` is read-only and returns a deterministic fingerprint, per-question before/after sections, reasons and character counts.
- `POST .../apply` requires that fingerprint (stale plans are rejected with 409), snapshots the original three sections in `answer_consolidation_items`, updates `question_answers`, and sets `questions.answers_consolidated_at` / `answers_consolidated_run_id`. `ContentSeeder` skips answer upserts for marked questions so restart seeding cannot undo consolidation.
- `POST .../runs/{id}/rollback` restores every original section and clears the marker (idempotent; skips questions owned by a newer consolidation run). Apply/rollback actions are appended to `audit_logs` and returned in the run history/audit endpoints.

## Session resilience during backend outages

`services/api.ts` clears the token and broadcasts `academy:unauthorized` only on HTTP **401** (and only if the token is still the one used by the failing request). Transient gateway errors (502/503/504), Render cold starts and network errors become readable `ApiError`s without touching the session. `AuthContext` keeps the token and authenticated user during such failures and keeps retrying session restoration (`/api/auth/me`) with the loading screen until the backend responds or returns 401, so a temporary Render wake never logs an admin out.

## Isolated Code Execution (Coding Practice + embedded Java Playground)

The Spring Boot process **never compiles or executes user-submitted code**. `PlaygroundService` serves seeded Playground exercises, validates input limits and compares output; `CodingService.runProblem` runs Coding Practice code against every seeded sample case, or a single custom-input attempt when `stdin`/`expectedOutput` is supplied. Both go through the single `CodeExecutionService` → `SandboxRunnerClient` proxy to a separately deployed hardened runner (`sandbox/`) configured by `PLAYGROUND_RUNNER_ENABLED`, `PLAYGROUND_RUNNER_URL` and `PLAYGROUND_RUNNER_TOKEN`. For method-style Coding Practice skeletons the backend appends a hidden per-problem `CodingHarness` that invokes the learner's method inside the sandbox; the learner's editor code is never modified. In the UI, Playground exercises are the embedded **Java Playground** tab in Coding Practice rather than a separate navigation section.

- Disabled by default. When disabled, unconfigured or unreachable, runs from both interfaces return HTTP 200 with `status: "UNAVAILABLE"`, `executed: false`, no fabricated output, and an explanatory message (the UIs still support editing, samples, hints and sample solutions).
- The client refuses plain HTTP for non-loopback hosts, disables redirect following, sends a short-lived bearer token, enforces connect/request timeouts, and parses malformed responses as an honest `ERROR` without throwing.
- The standalone `sandbox/runner.py` compiles/runs Java inside a restrictive container deployment documented in `sandbox/README.md`: non-root user, read-only root filesystem, tmpfs `/tmp`, dropped capabilities, no-new-privileges, CPU/memory/PID limits, private network with no external egress, and per-request compile/run timeouts and output caps. gVisor/Kata or microVM-per-submission is recommended for stronger multi-tenant isolation. The language field and runner handlers are structured to add languages without changing the API contract.

### SQL Practice execution

SQL practice runs entirely in the browser using `@electric-sql/pglite`, a PostgreSQL-compatible WebAssembly build. For each run, `frontend/src/utils/sqlRunner.ts` creates a brand-new in-memory database, executes only the exercise's schema and sample-data SQL from the API, then runs the learner's SQL with typed array rows. It parses the stored psql-style expected output, compares columns/rows/values with numeric tolerance, and returns Passed/Failed or the SQL error, actual table, expected table and elapsed time. The in-memory database is closed after each run. This never connects to Neon, never includes production database credentials in the frontend, and adds no server-side SQL execution endpoint; learner progress remains in the existing `sql_exercises` progress records.

## AI design

- Provider configuration lives in `ai_provider_configuration` (base URL, model, limits, key **env var name**). The actual key is read from environment (`AI_API_KEY` by default) or `APP_AI_*` properties; it is never stored in the DB or returned.
- `AiStatus` reports enabled/keyConfigured/available/quota and a human message. Missing configuration yields HTTP 409 `AI_NOT_CONFIGURED`; quota exhaustion yields 429 `AI_LIMIT_REACHED`; provider failure yields 502 `AI_PROVIDER_ERROR` — never fabricated content.
- Rule-based mock evaluation (`RuleBasedEvaluator`) is a deterministic heuristic scoring keyword coverage, answer length/structure and practical signals, and labels feedback as heuristic. It is always available so the core study loop works offline.
- AI mock evaluation requires strict JSON output validated against the expected schema; malformed responses fail honestly and usage is recorded.
- The assistant endpoint (`POST /api/ai/chat`) is optional and quota-limited.

## Revision engine

`SpacedRepetition` implements an SM-2 style scheduler: self-ratings 1–5 map to quality bands:

- 1–2: reset repetitions, retry in 4 hours (rating 1) or 1 day (rating 2)
- 3: learning, 2-day interval
- 4–5: repetition count increases; first success = 1 day, second = 6 days, later = `round(previous * easeFactor)`; ease factor updated by quality and floored at 1.3.

Every attempt (question attempt, mock answer, review) updates `user_progress` and schedules `next_review_at`. The revision queue lists due items, upcoming calendar and aggregate stats.

## Roadmaps

Roadmap generation distributes subjects, questions, coding/design/scenario tasks and revision checkpoints across the requested window and daily minutes. Task rows link to concrete content by ID and slug. `PATCH /api/roadmaps/tasks/{taskId}` updates status/date; `POST /api/roadmaps/{id}/adapt` reschedules incomplete work based on completion pace.

## Frontend architecture

- `src/services/api.ts`: typed fetch wrapper, bearer token storage, unified `ApiError`, query serialization, transient-outage token retention, 401-only session invalidation broadcast.
- `AuthContext` / `ThemeContext`: session restore with retry during Render wake/outages, login/logout, dark/light theme (public registration UI is removed).
- `Layout`: grouped sidebar (Overview, Practice, Study Plan, Workspace, full curriculum), global search, mobile drawer, admin entry.
- TanStack Query for server state and cache invalidation after mutations; React Router routes for every module.
- `@monaco-editor/react` configured to load the locally bundled `monaco-editor` (no runtime CDN dependency). Draft code/SQL is persisted in `localStorage`; Coding Practice shows Run Code, Reset Code and per-test-case Passed/Failed with expected vs actual output, compile errors, stderr and timing, plus a **Custom input run** panel (`stdin`, optional expected output, sample-fill buttons, stdout/stderr/compilation/timing and comparison). The Java Playground is an embedded tab in Coding Practice (`?tab=playground`) using the same lazy `CodeEditor` with exercise selection, samples, hints, sample solutions, stdin, output/compile-error panels and clear `UNAVAILABLE` messaging; `/playground` redirects there and no separate menu entry remains. SQL Practice has a SQL editor with Run SQL/Reset, in-memory PGlite execution, results table, SQL errors, expected-vs-actual comparison, Passed/Failed and elapsed time. Explanatory copy across Question Bank, Coding Practice, SQL/Admin/AI/ingestion/cleanup screens is kept in compact `InfoHint` info popovers while headings, controls, validation and status messages remain visible.
- Admin Console includes an Answer Consolidation tab (deterministic preview with diffs, fingerprint-confirmed apply, run history with preserved originals, rollback and audit) and a Bank Cleanup tab that starts/surveys persistent background jobs, polls live analysis/apply progress, restores saved previews/errors after browser refresh, resumes interrupted/failed jobs, confirms fingerprint-based apply, and manages run history, manual restore/reversal and audit history.
- Charts are hand-built SVG/CSS to keep the bundle dependency-light; no external chart library.

## Trade-offs

- Modular monolith keeps deployment free-tier friendly and transactions simple; heavy ingestion/AI calls are synchronous and could move to a queue later.
- JSON arrays stored as TEXT columns keep the schema simple and portable at the cost of DB-level querying inside arrays.
- In-memory rate limiting is correct for a single instance; multi-instance deployment should move counters to Redis/Postgres.
