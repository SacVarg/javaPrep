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
   └─ Optional OpenAI-compatible AI client (outbound HTTPS, env-based key)
   │
   ▼
PostgreSQL 17
```

The backend follows a package-by-feature structure under `com.academy`:

| Package | Responsibility |
| --- | --- |
| `auth` | Login (email or username), JWT issue/parse, password change, rate limits; public registration endpoint guarded and disabled by default |
| `user` | Profile, preferences, bookmarks, personal notes, entity title resolution |
| `question` | Subjects, topics, subtopics, questions, answers, follow-ups, relations, search |
| `coding` | Coding problems, test cases, attempts, SQL exercises |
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
- **Audit:** security-relevant actions (auth, admin, AI config, ingestion, mock interview completion) append to `audit_logs`; audit failures are logged and never break the business transaction.
- **CORS:** explicit allowed origins list from configuration.

## SSRF-safe resource ingestion

`ResourceIngestionService.ingestUrl` runs synchronous, admin-only ingestion with layered defenses:

1. URL must be `http`/`https`, no userinfo, length bounded, host not in a blocked list (localhost, metadata hosts, `.local`, `.internal`, etc.).
2. Port restricted to 80/443.
3. DNS resolution validates every returned address is public (rejects loopback, private, link-local, CGNAT 100.64/10, multicast, ULA, IPv6 loopback/link-local). Trailing-dot hostnames and IPv6 brackets normalized.
4. Manual redirect handling (max 3 hops); every redirect target is re-validated through the same checks, not just the initial URL.
5. `robots.txt` fetched (64 KB cap) and matched for the target path with Allow/Disallow longest-prefix handling.
6. Content-Type allowlist (`text/html`, `application/xhtml+xml`, `text/plain`); response body capped at 2 MB (`APP_INGESTION_MAX_BYTES`); connect/request timeouts. If a public site blocks direct server fetches or returns a bot-protection challenge, a generic reader fallback is tried (for example a translation proxy derived from the public hostname); redirects/SSRF checks are re-validated on every hop and the original source URL is preserved on the resource and job.
7. Extracts existing Q&A pairs deterministically with Jsoup from common layouts (schema.org FAQ JSON-LD/microdata, `details/summary`, question headings, accordion/FAQ classes, tables, definition lists, bold Q&A and plain Q/A text). Metadata comes from Open Graph/Twitter/meta tags and readable content preserves headings, lists and code blocks including Medium-style `<br>` line breaks inside `<pre>`. Subject/topic detection and title/tag normalization run without AI; extracted pairs are deduplicated against the existing question bank and within the page.
8. A limited readable excerpt, metadata, summary and attribution are saved as a `DRAFT` resource, and extracted pairs become `DRAFT` questions linked to the resource/job with the original source URL in their references. Admins review/edit/approve/publish; published questions appear in the matching subject/topic learning sections. If no Q&A can be extracted, the job is marked `FAILED` with a specific error (never a false success).
9. Ingestion is not wrapped in a single long transaction, so failed job records persist even when the fetch/extraction fails.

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

- `src/services/api.ts`: typed fetch wrapper, bearer token storage, unified `ApiError`, query serialization, 401 broadcast.
- `AuthContext` / `ThemeContext`: session restore, login/logout, dark/light theme (public registration UI is removed).
- `Layout`: grouped sidebar (Overview, Practice, Study Plan, Workspace, full curriculum), global search, mobile drawer, admin entry.
- TanStack Query for server state and cache invalidation after mutations; React Router routes for every module.
- `@monaco-editor/react` configured to load the locally bundled `monaco-editor` (no runtime CDN dependency). Draft code/SQL is persisted in `localStorage`.
- Charts are hand-built SVG/CSS to keep the bundle dependency-light; no external chart library.

## Trade-offs

- Modular monolith keeps deployment free-tier friendly and transactions simple; heavy ingestion/AI calls are synchronous and could move to a queue later.
- JSON arrays stored as TEXT columns keep the schema simple and portable at the cost of DB-level querying inside arrays.
- In-memory rate limiting is correct for a single instance; multi-instance deployment should move counters to Redis/Postgres.
