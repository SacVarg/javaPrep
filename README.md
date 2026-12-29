# Backend Interview Academy

An AI-assisted preparation platform for Java backend interviews. It combines a structured curriculum, coding/SQL practice, HLD/LLD system design, production troubleshooting scenarios, spaced-repetition revision, adaptive study roadmaps, mock interviews and progress analytics.

- **Frontend:** React 18, TypeScript, Vite 5, Tailwind CSS 3, React Router 6, TanStack Query 5, Monaco Editor (bundled locally), custom SVG charts.
- **Backend:** Java 21, Spring Boot 3.3, Spring Security (JWT), Spring Data JPA/Hibernate, Flyway, PostgreSQL 17, springdoc OpenAPI.
- **Optional AI:** OpenAI-compatible chat completions for mock-interview evaluation and the study assistant. Everything core works without any AI key; when AI is missing the UI says so and rule-based evaluation is clearly labeled as heuristic. Question-bank cleanup, duplicate checks and answer consolidation are deterministic and never call AI.
- **Hands-on practice without execution:** Coding Practice and SQL exercises are complete study references — problem statements, examples, starter code or schema, sample data, expected results and expandable reference answers with explanations. No user code or SQL is compiled or executed anywhere: there is no Java runner, sandbox, browser database engine or server-side SQL execution endpoint. Java drafts are kept locally in the browser for editing practice, and progress is self-assessed.
- **Recommended free-tier deployment:** GitHub Pages (frontend) + Render (backend Docker service) + Neon (PostgreSQL). See [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) and [docs/COMPLETION_GUIDE.md](docs/COMPLETION_GUIDE.md).

## Quick start (local)

Prerequisites: Java 21, Maven 3.9+, Node 20+, PostgreSQL 15+.

```bash
# 1. Create databases (once)
createdb academy
createdb academy_test

# 2. Backend (local profile uses localhost PostgreSQL, seeds content, Flyway migrates schema)
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=local

# 3. Frontend (Vite proxies /api to http://localhost:8080)
cd frontend
npm install
npm run dev
```

Open http://localhost:5173 and sign in with an account created by an administrator (public registration is disabled by default; set `APP_REGISTRATION_ENABLED=true` only if you explicitly want self-signup). Seed content is available immediately.

See [docs/LOCAL_SETUP.md](docs/LOCAL_SETUP.md) for configuration details, [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) for Docker/GitHub Pages/Render/Neon instructions and [docs/PROJECT_PROGRESS.md](docs/PROJECT_PROGRESS.md) for an honest status report.

## Feature map

| Area | What works |
| --- | --- |
| Curriculum | 20 subjects grouped into categories, topics/subtopics, 186 seeded interview questions |
| Question bank | Filters by subject/topic/subtopic/difficulty/experience/type/status/bookmark, full-text search, pagination |
| Question detail | Quick, detailed and real-world answers; practical example; code; mistakes; interviewer expectations; follow-ups; related; references; notes; self-rated attempt |
| Question bank cleanup (admin) | Deterministic, no-AI persistent background analysis (batch checkpoints survive request timeouts, Render restarts and outages) and fingerprint-confirmed apply in idempotent DB batches; resumes interrupted jobs without repeating completed work, prevents concurrent cleanup jobs, retains most complete copy per duplicate group and soft-archives duplicates (never deletes); preserves answers/code/references/metadata; confident subject/topic corrections only with `Needs Review` for uncertain items; audit history, per-question restore and full run reversal. |
| Answer consolidation (admin) | Deterministic preview of duplicate Interview-ready / Detailed technical / Real-world answer sections across existing questions (including imported/edited database records). Preview is read-only and fingerprinted; apply keeps distinct content and code, snapshots every original section, protects consolidated records from seeder overwrites, records audit history, and supports full rollback restoring all original sections. |
| Similarity preflight | Admin question create/edit runs the same normalization/similarity/taxonomy checks, shows matches and a category suggestion, warns before save, and requires an explicit `acknowledgeSimilar=true` to save a flagged question as distinct. URL ingestion saves near-similar drafts with warning metadata instead of rejecting them; exact-title duplicate skipping is retained. |
| Coding practice | 19 Java problems, each with problem statement, constraints, input/output format, worked example, starter code, hints, complexity analysis, edge cases, sample test cases and a clearly separated expandable **View Solution** section containing the complete Java solution, approach, explanation, complexity and edge cases. Monaco editor for a locally persisted draft, Reset Code, bookmark/progress controls and self-assessed attempt recording (`I solved it` / `Not yet`). Difficulty/topic/status filters, search, stats and bookmarks are preserved. No code is executed |
| SQL exercises | 10 exercises, each with problem statement, schema, sample records, expected result, hint and a clearly separated expandable **View SQL Answer** section containing the reference query and explanation, plus bookmark and progress controls. Static reference content only — no browser or server-side SQL execution |
| System design | 8 problems (4 HLD, 4 LLD) with requirements, capacity estimation, APIs, data model, scaling, failure handling, security, trade-offs, Java sketch |
| Production scenarios | 12 incident/troubleshooting scenarios with symptoms, investigation, root causes, resolution, prevention and interview narration |
| Mock interviews | 13 modes, rule-based evaluation always available; AI evaluator when provider configured and quota remains; per-dimension scores, feedback, missing concepts, model answer; attempts feed revision |
| Revision engine | SM-2 style scheduling, due queue, ratings, upcoming calendar, stats |
| Roadmaps | Generate 30/45/60/90-day or custom plans; day-by-day tasks linked to content; task status; adapt to progress |
| Resources | 44 curated resources with attribution; admin URL ingestion extracts existing interview Q&A from varied page layouts (FAQ JSON-LD/microdata, accordions, headings, tables, definition lists, Q/A text), classifies, deduplicates exact titles against the bank, flags near-similar drafts with warnings, preserves source URLs, and saves drafts for admin edit/approval/publish; SSRF protections included |
| Analytics | Daily activity chart, mastery by subject, difficulty mix, coding/mock/revision stats, streaks |
| Workspace | Global search, bookmarks, personal notes, AI assistant, profile/goals, settings, admin console |
| Security | JWT HS256, BCrypt, public registration disabled by default with admin-only username/password account management, role-based admin endpoints, rate limits, validation, ownership-scoped resources |

## Tests

```bash
# Backend: 128 unit/integration tests + 1 Testcontainers IT (auto-skips without Docker)
cd backend && mvn verify

# Frontend: 35 Vitest/RTL tests + production build
cd frontend && npm test && npm run build
```

Backend integration tests use PostgreSQL database `academy_test` via `application-test.yml` by default. Override with `TEST_DB_URL`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD`.

## Repository layout

```
backend/    Spring Boot modular monolith, Flyway schema, YAML seed content, tests
frontend/   React/TypeScript SPA
docs/       Architecture, API, database, setup, deployment, content and progress docs
scripts/    Smoke test and local verification helpers
.github/    CI workflow and GitHub Pages frontend deployment workflow
```

## Honest limitations

- Seed curriculum is intentionally quality-first: 186 questions across 20 subjects, including system design and production troubleshooting.
- Coding Practice and SQL exercises intentionally do not execute code or SQL. They provide complete reference solutions, explanations and self-assessment so learners can study and verify their own work locally; no sandbox/runner infrastructure or browser database engine is bundled or required.
- AI features require an external provider key; no AI key is bundled. AI calls are synchronous and subject to a per-user daily limit.
- Testcontainers integration test requires Docker; the local environment used for verification had no Docker so it was skipped locally, but it passes in GitHub Actions CI after the Testcontainers 1.21.4 upgrade.
- Rate limiting and ingestion throttling are in-process (fine for a single instance; use a shared store for multi-instance deployments).
- No email verification, password reset or refresh-token rotation yet.
- The backend and frontend are deployed on Render and GitHub Pages with Neon PostgreSQL; Flyway migrations (including `V8__remove_coding_playground.sql`) run automatically on backend deploy.

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Database](docs/DATABASE.md)
- [API](docs/API.md)
- [Local setup](docs/LOCAL_SETUP.md)
- [Deployment](docs/DEPLOYMENT.md)
- [Content guidelines](docs/CONTENT_GUIDELINES.md)
- [Project progress](docs/PROJECT_PROGRESS.md)
- [Completion guide](docs/COMPLETION_GUIDE.md) — GitHub Pages / Render / Neon deployment and limitation remediation roadmap
