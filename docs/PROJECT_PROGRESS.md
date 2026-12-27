# Project Progress & Verification Report

Last verified: 2026-12-27 (local full suites + live Render/GitHub Pages health checks)

> **Latest change set:** (1) Admin answer consolidation (`V7__answer_consolidation.sql`) with deterministic duplicate-section preview, fingerprinted apply preserving every original section, seeder protection, run history, audit and full rollback — tested for admin auth, stale/missing fingerprints, unique content/code preservation, rollback and seeder behavior. (2) SQL Practice now executes real PostgreSQL-compatible SQL in the browser via isolated in-memory PGlite databases with results, SQL errors, expected-vs-actual comparison, Passed/Failed, elapsed time, Reset and preserved progress. (3) Coding Practice includes custom stdin + optional expected-output runs through the same isolated runner endpoint, and the former Playground is embedded as a **Java Playground** tab inside Coding Practice (separate nav removed, `/playground` redirects). (4) Explanatory UI copy was moved into compact `InfoHint` popovers across requested screens while preserving headings, controls, validation/status and security messaging. **Verified locally:** 158 backend unit/integration tests and 50 frontend tests pass, TypeScript and production builds pass; all 10 seeded SQL solutions pass PGlite comparison. **Live:** Render backend health `UP`, GitHub Pages frontend HTTP 200. The separate hardened Java runner is still not deployed/enabled on the free-tier blueprint, so live Java Run Code remains `UNAVAILABLE`.

This document records what is implemented, what was actually executed and observed, and what remains. It intentionally separates **verified** work from **prepared but not executed** work.

## 1. Current status

The application is implemented as a working full-stack project:

- **Frontend:** 30 page modules (28 top-level pages plus admin tabs and shared components) with React 18 + TypeScript + Vite 5 + Tailwind 3; SQL execution uses bundled `@electric-sql/pglite` in the browser.
- **Backend:** 39 PostgreSQL tables, JWT security, rate limiting, Flyway migrations (V1–V7), YAML seeding, spaced repetition, roadmaps, mock interviews, optional AI integration, resumable question-bank cleanup, answer-section consolidation and SSRF-safe resource ingestion (Java 21 + Spring Boot 3.3.5).
- **Content loaded into PostgreSQL 17:** 20 subjects, 186 questions, 19 coding problems, 10 SQL exercises, 8 system-design problems, 12 production scenarios, 44 learning resources and 4 playground exercises.
- **Tests:** 158/158 backend unit/integration tests pass locally (including real sandbox runner harness checks and all 19 seeded reference solutions); the 1 additional Testcontainers IT is skipped locally (no Docker) and runs in GitHub Actions CI. 50/50 frontend Vitest/Testing Library tests pass; `tsc --noEmit` and the production build succeed.
- **Runtime smoke and live checks:** packaged backend runtime smoke passed earlier; live Render health endpoint `https://java-prep-api.onrender.com/api/health` is `UP` and the GitHub Pages site returns HTTP 200.
- **Not executed in this environment:** local `docker compose up`, live external AI provider calls, deployment of the separate hardened Java sandbox runner (no sandbox host credentials), and applying answer consolidation to live production data (requires an authenticated production admin; the feature is deployed and ready in Admin Console). SQL Practice does not require Neon access because PGlite runs against isolated in-memory sample databases.

## 2. Implemented files

### Root and operations

| Path | Purpose |
| --- | --- |
| `README.md` | Project overview, feature map, quick start, honest limitations |
| `docker-compose.yml` | Local full-stack stack (PostgreSQL + backend + nginx frontend) |
| `.env.example` | Documented non-secret environment template |
| `render.yaml` | Render Blueprint: backend Docker web service only; expects external Neon/Render PostgreSQL credentials |
| `frontend/Dockerfile`, `frontend/nginx.conf` | SPA build and production nginx (same-origin `/api` proxy) |
| `frontend/wrangler.toml`, `frontend/public/_redirects`, `frontend/public/_headers` | Optional Cloudflare Pages alternative build/redirect/security-header configuration |
| `frontend/vite.config.ts`, `frontend/src/main.tsx` | Configurable Vite base path and Router `basename` for GitHub Pages subpath hosting |
| `backend/Dockerfile`, `backend/.dockerignore`, `frontend/.dockerignore`, `.gitignore` | Container and repository hygiene (JVM heap capped at 60% for small Render instances) |
| `.github/workflows/ci.yml` | CI: backend Maven verify with PostgreSQL 17 + frontend npm test/build + GitHub Pages subpath build + Docker image builds |
| `.github/workflows/pages.yml` | GitHub Pages deployment for the frontend (`VITE_BASE_PATH=/<repo>/`, `404.html` SPA fallback, `.nojekyll`) |
| `scripts/smoke-test.sh` | Authenticated end-to-end runtime API smoke script |
| `scripts/verify-local.sh` | Convenience wrapper for backend verify, frontend tests and build |
| `docs/ARCHITECTURE.md` | Module map, security, SSRF/AI/revision/roadmap design, trade-offs |
| `docs/DATABASE.md` | Schema tables, conventions, migrations and seeded data counts |
| `docs/API.md` | Endpoint reference, payloads, enums and error envelope |
| `docs/LOCAL_SETUP.md` | Local prerequisites, commands, env vars, tests and troubleshooting |
| `docs/DEPLOYMENT.md` | Free-tier deployment instructions, production env, hardening and CI/CD |
| `docs/CONTENT_GUIDELINES.md` | Seed schema, quality bar and honest content-volume note |
| `docs/PROJECT_PROGRESS.md` | This verification and remaining-work report |
| `docs/COMPLETION_GUIDE.md` | Step-by-step GitHub Pages + Render + Neon deployment and limitation remediation roadmap |

### Backend (`backend/src/main/java/com/academy/`)

**Configuration, common, security, seeding**

- `configuration/`: `SecurityConfig`, `AppProperties`, `DatabaseUrlEnvironmentPostProcessor` (normalizes `postgres://` / `postgresql://` to JDBC), bootstrap admin/demo user creation, Spring factories registration.
- `common/`: API error envelope and exception handler, pagination response, enums, JSON/text helpers, audit log service/entity/repository.
- `auth/`: login (email or admin-created username)/me/change-password, guarded opt-in register endpoint disabled by default, BCrypt passwords, JWT HS256 issue/parse, auth rate limiting filter/service, request validation; admin user management in `user/` (create username/password, activate/deactivate, reset password, delete).
- `seed/`: idempotent YAML `ContentSeeder` covering subjects, questions/answers/follow-ups/relations, coding problems/test cases, SQL exercises, system design, scenarios and resources.
- `health/`: `GET /api/health` liveness endpoint plus Spring Actuator health.

**Domain modules**

- `user/`: profile/goals, bookmarks, personal notes, entity title resolution for mixed entity types.
- `question/`: subjects, topics, subtopics, question list/filter/detail/adjacent, attempt recording, progress update, answer formats and follow-ups.
- `coding/`: coding problem list/detail/topic list, hidden solution until `includeSolution=true`, attempt recording, SQL exercise list/detail.
- `systemdesign/`: HLD/LLD list/detail with progress, bookmarks and notes.
- `scenario/`: production troubleshooting scenarios list/detail.
- `learning/`: generic progress, spaced-repetition service integration, roadmap generation, task updates and roadmap adaptation.
- `revision/`: due queue, review submission, upcoming schedule and revision stats.
- `interview/`: mock interview session creation (13 modes), question sequencing, answer submission, finish-early, rule-based evaluator and optional AI evaluator path; sessions feed attempts into the revision engine.
- `ai/`: provider status/config, OpenAI-compatible chat client, assistant chat endpoint (`/api/ai/chat`), admin config endpoints, usage/quota tracking. No API key is stored in or returned from the database.
- `resource/`: curated resource listing/detail, manual resource creation, admin URL ingestion with SSRF validator (scheme/userinfo/port/host/DNS/redirect/robots/content-type/size/timeout checks), deterministic multi-layout Q&A extractor (`InterviewQaExtractor`), classifier, title normalization/dedupe (`QuestionKeys`), draft question persistence, review/edit/approve/publish and delete, extraction history.
- `dashboard/`: readiness summary, counts, weak/strong topics, upcoming revisions, recent activity, streak and goals.
- `analytics/`: daily activity, subject mastery, difficulty breakdown, coding, mock trend, revision health and streaks.
- `search/`: cross-entity search with type filter, pagination and client routes.

### Frontend (`frontend/src/`)

- Core: `main.tsx`, `App.tsx` (all routes + auth guards), `monaco.ts` (locally bundled Monaco + worker), `index.css`, `vite-env.d.ts`.
- API/types: `services/api.ts` (Bearer token, JSON, query params, `ApiError`, 401 broadcast), `types/api.ts`.
- Contexts/components: `AuthContext`, `ThemeContext`, `Layout` (grouped sidebar with dynamic curriculum links, mobile drawer, global search, theme toggle), `components/ui.tsx` primitives (badges, cards, tabs, progress, toast, markdown renderer, empty/error/loading states), `components/nav.ts`.
- Pages (28):
  - Auth: `LoginPage` (no public registration page/link/account-info section; `/register` redirects to `/login`)
  - Overview: `DashboardPage`, `AnalyticsPage`
  - Curriculum/questions: `SubjectsPage`, `SubjectDetailPage`, `QuestionsPage`, `QuestionDetailPage`
  - Practice: `CodingPage`, `CodingProblemPage` (Monaco editor draft, hints, solution reveal, attempt), `SqlPage`, `SystemDesignPage`, `SystemDesignDetailPage`, `ScenariosPage`, `ScenarioDetailPage`, `MockInterviewsPage`, `MockInterviewSessionPage`
  - Study plan: `RevisionPage`, `RoadmapsPage`, `RoadmapDetailPage`, `ResourcesPage`, `BookmarksPage`, `NotesPage`
  - Workspace/admin: `SearchPage`, `AssistantPage`, `ProfilePage`, `SettingsPage`, `AdminPage`
- Tests: `src/test/setup.ts`, `api.test.ts`, `ui.test.tsx`, `LoginPage.test.tsx`.

## 3. Schema (verified from Flyway migration)

`backend/src/main/resources/db/migration/V1__init_schema.sql` creates **29 tables**:

- Identity: `users`, `audit_logs`
- Curriculum: `subjects`, `topics`, `subtopics`, `questions`, `question_answers`, `follow_up_questions`, `question_relations`
- Practice content: `coding_problems`, `coding_test_cases`, `coding_attempts`, `sql_exercises`, `system_design_problems`, `production_scenarios`, `learning_resources`, `resource_ingestion_jobs`
- Learning state: `user_progress`, `user_question_attempts`, `revision_schedule`, `learning_paths`, `learning_tasks`, `bookmarks`, `personal_notes`
- Mock interviews: `mock_interviews`, `mock_interview_questions`, `mock_interview_answers`
- AI: `ai_provider_configuration`, `ai_usage`

Hibernate uses `ddl-auto: validate`; Flyway owns all schema changes.

## 4. Verification actually run

### Backend tests

Command (with the environment's required `LD_PRELOAD` shim for Java 21 on this host):

```bash
cd backend
LD_PRELOAD=/tmp/fixexec/fixexec.so mvn -B verify
```

Observed result:

- **Surefire (unit + API integration): 92 tests run, 0 failures, 0 errors, 0 skipped** — includes `AcademyApiIntegrationTest` (15 full MockMvc API flow tests against PostgreSQL `academy_test`), `InterviewQaExtractorTest` (9 extraction layout/dedupe/failure tests including Medium-style headings/code/lists), `ResourceIngestionServiceExtractionTest` (2 metadata/readable-content and reader-fallback URI tests), URL safety (28), `AuthServiceRegistrationTest` (registration disabled default), robots parsing (6), JWT (6), spaced repetition (8), rule-based evaluator (4), DB URL normalization (4), content generator (6), data initializer (3).
- **Failsafe Testcontainers locally: 1 test skipped** (`PostgresTestcontainersIT`, `@Testcontainers(disabledWithoutDocker = true)`) because no Docker socket exists here. It is not reported as passing locally.

**GitHub Actions CI (verified after push):**

- First CI run exposed that Testcontainers 1.20.4 used Docker API client 1.32 while the GitHub runner's Docker Engine 29 requires a minimum of API 1.40; the IT skipped. `testcontainers.version` was upgraded to 1.21.4 (1.x coordinates, handles newer Docker engine API negotiation).
- Re-run [51494125296](https://github.com/SacVarg/javaPrep/actions/runs/51494125296) passed:
  - Backend surefire: 89 tests, 0 failures, 0 errors, 0 skipped.
  - Backend failsafe: `PostgresTestcontainersIT` **1 test run, 0 failures, 0 skipped** — started `postgres:17-alpine`, applied Flyway, seeded content and served authenticated curriculum requests.
  - Frontend: `npm ci`, 12 tests passed, production build succeeded.
- CI logs previously showed non-failing deprecation annotations for Node 20-based GitHub Actions; actions were upgraded to current major versions (`checkout@v7`, `setup-java@v6`, `setup-node@v7`, `upload-artifact@v7`). A `containers` job now builds both Docker images (`backend/Dockerfile` and `frontend/Dockerfile`) on push; this verified both image builds in CI.
- See `docs/COMPLETION_GUIDE.md` for the GitHub Pages + Render + Neon deployment walkthrough and a prioritized plan to close the remaining limitations.
- CI frontend job additionally verifies the GitHub Pages subpath build (`VITE_BASE_PATH=/<repo>/`), and `.github/workflows/pages.yml` deploys the frontend when the `VITE_API_BASE_URL` repository variable and Pages source are configured.
- `BUILD SUCCESS`.

### Frontend tests and build

```bash
cd frontend
npm test
npm run build
```

Observed result:

- **Vitest: 3 test files, 12 tests passed, 0 failed** (`api.test.ts` 5, `ui.test.tsx` 4, `LoginPage.test.tsx` 3).
- `tsc --noEmit` and Vite production build succeeded; 1666 modules transformed.
- Vite emits a chunk-size warning for the locally bundled Monaco editor (~3.9 MB raw / ~996 KB gzip, split into its own `monaco` chunk). This is a performance note, not a build failure.

### Runtime verification

- Started the packaged jar with the `local` profile against PostgreSQL 17.
- Seed log observed: `Content seed complete ...: 186 questions, 19 coding problems, 10 SQL exercises, 8 system design problems, 12 scenarios, 44 resources, 0 cross-links`.
- `scripts/smoke-test.sh` uses admin-created username/password accounts when public registration is disabled. Verify health, admin login, admin-created user login/role guards/reset/activate/delete, curriculum, question attempts, coding problems, SQL, system design, scenarios, resources, revision due, roadmaps, bookmarks, notes, dashboard, analytics, search and AI status. Set `SMOKE_INGEST_URL` to a public page with interview Q&A to exercise extraction → draft review → publish → delete; extraction failures must return 422 and a failed job.
- Without `AI_API_KEY`, `GET /api/ai/status` reports `keyConfigured=false` / `available=false`; `POST /api/ai/chat` was verified to return HTTP 409 with code `AI_NOT_CONFIGURED` instead of fabricated output. Rule-based mock interviews remain available.

## 5. Not verified / not executed

| Item | Why | What exists instead |
| --- | --- | --- |
| Local `docker compose up` | No Docker daemon in the local verification environment | Dockerfiles, compose file and nginx config were written and reviewed; CI `containers` job builds both images successfully. The full compose stack has not been started |
| Local Testcontainers execution | No Docker socket locally; the test was skipped there | `PostgresTestcontainersIT` ran and passed in GitHub Actions CI (see above) after upgrading Testcontainers to 1.21.4 |
| Cloud deployment to Render / GitHub Pages / Neon | No provider credentials/tokens or account access in this environment | `render.yaml` (backend-only Blueprint), `.github/workflows/pages.yml` (GitHub Pages frontend with `/javaPrep/` base path), and the step-by-step guides in `docs/COMPLETION_GUIDE.md` and `docs/DEPLOYMENT.md` |
| Live AI provider call (chat / AI mock evaluation) | No `AI_API_KEY` configured | Provider abstraction, status/config/chat endpoints, quota tracking, strict response validation and graceful 409/429 behavior verified; rule-based evaluator tested |
| `scripts/verify-local.sh` as a single wrapper | Individual commands were run separately | Script present; same commands passed individually |
| Browser E2E/visual testing | No browser automation suite was added | Vitest/RTL tests for API client, UI primitives and login flow; TypeScript and production build pass |

## 6. Honest limitations and remaining work

1. **Seed volume is quality-first.** 186 questions across 20 subjects exercise every feature, including system design and production troubleshooting, but are not a 300+ question commercial bank. Expansion should follow `docs/CONTENT_GUIDELINES.md`.
2. **Code execution boundaries.** Java execution for Coding Practice (including the embedded Java Playground tab) is implemented through the separate hardened `sandbox/` runner but remains disabled on the free-tier Render deployment until a sandbox-capable host is provisioned and verified. SQL Practice executes in the browser via isolated in-memory PGlite databases (sample data only, no production credentials); it never executes SQL on the backend or against Neon. Coding attempt self-assessment/progress records remain unchanged.
3. **Single-instance rate limiting.** Auth and ingestion limits are in-process. Multi-instance deployments need Redis/Postgres/shared-gateway limits.
4. **Auth lifecycle gaps.** No email verification, password-reset flow, refresh-token rotation or token revocation list; changing a password does not invalidate previously issued JWTs before expiry. Tokens live in `localStorage` and are sent as Bearer headers.
5. **Synchronous external work.** URL ingestion and AI calls run in request threads with timeouts. A production-scale system should move them to a background job queue; ingestion limits (3 redirects, 2 MB body, 64 KB robots, allowed content types) are intentionally conservative.
6. **AI availability depends on external configuration.** No provider key is bundled. Without it the assistant is unavailable and mock interviews use clearly labeled rule-based heuristics; automated AI evaluation is untested against a live provider in this environment.
7. **Content claims are not machine-verified for factual correctness.** Seed solutions/explanations were authored and pass schema/seed validation; only the seeded test fixtures and API behavior are automated tests. No automated judge validates every reference solution.
8. **Production Java runner and manual data action.** Render/GitHub Pages/Neon are live and health-verified, and Flyway V7 deploys automatically, but the isolated Java runner needs a separate sandbox-capable host (GKE gVisor or similar) plus `PLAYGROUND_RUNNER_ENABLED/URL/TOKEN` configuration and a real compile/run smoke test. Answer consolidation must be reviewed and applied by a production admin in **Admin Console → Answer Consolidation** (preview → inspect → apply; rollback available). Local `docker compose up` end-to-end has not been run here.
9. **Local Docker unavailable; CI covers Testcontainers and image builds.** The GitHub Actions CI workflow was verified green, including `PostgresTestcontainersIT` against `postgres:17-alpine`, backend/frontend test suites and building both Docker images. `docker compose up` end-to-end has not been run locally.
10. **Frontend test depth.** 50 tests now cover API/UI/login, cleanup and answer-consolidation tabs, SQL runner/UI, coding custom stdin runs and Coding Practice/Playground tab integration; many remaining content pages are validated through strict TypeScript compilation, production build, backend integration tests and live smoke checks rather than exhaustive browser E2E. More browser E2E/accessibility coverage would be valuable.

## 7. Suggested next steps (priority order)

1. Provision a sandbox-capable host for `sandbox/` (for example GKE Standard with a gVisor `runsc` node pool and Dataplane V2 egress-deny NetworkPolicy), verify `/health` plus an authenticated `/run` Java compile/run smoke test, then set `PLAYGROUND_RUNNER_ENABLED=true`, `PLAYGROUND_RUNNER_URL` and `PLAYGROUND_RUNNER_TOKEN` on Render and verify Coding Practice/Custom stdin/Java Playground end-to-end. In parallel, a production admin should run **Admin Console → Answer Consolidation** preview/inspect/apply (with rollback available) against live Neon data.
2. Expand question/coding/design/scenario seeds deliberately with subject-specific depth.
3. Run a full `docker compose up` smoke test where Docker is available and add image vulnerability scanning; consider pinning GitHub Actions by commit SHA for stricter supply-chain policy.
4. Add shared rate-limit storage and background processing for ingestion/AI if running more than one instance or under meaningful load.
5. Add email verification/password reset and refresh-token rotation if moving beyond a personal/demo deployment.
6. Add page-level and E2E browser tests plus a lazy-loaded Monaco route to reduce initial bundle size.
