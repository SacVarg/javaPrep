# Completion Guide — Deployment and Limitation Roadmap

This guide takes the project from the current verified state (CI green, local smoke passed) to a deployed and progressively hardened product. The recommended free-tier deployment is **GitHub Pages** (frontend) + **Render** (backend) + **Neon** (PostgreSQL). Follow Phase 1 for a live deployment, then Phase 2+ to close the remaining limitations honestly.

Secrets must only be entered in provider dashboards, GitHub Actions secrets, or an untracked local `.env`. Never commit tokens or paste them into chat/issues.

---

## 1. Target architecture (recommended free-tier split)

```
GitHub Pages                        Render Web Service              Neon PostgreSQL
https://<user>.github.io/<repo>/ ──▶ https://<api>.onrender.com  ──▶ jdbc:postgresql://...?sslmode=require
React/Vite static bundle            Spring Boot Docker image        Flyway + seeded content
  VITE_API_BASE_URL                   SPRING_PROFILES_ACTIVE=prod
  deployed by pages.yml               APP_CORS_ALLOWED_ORIGINS=https://<user>.github.io
```

- **Frontend:** GitHub Pages via `.github/workflows/pages.yml`, built under `/javaPrep/` with a `404.html` SPA fallback. Cloudflare Pages configuration remains in the repo as an optional alternative.
- **Backend:** Render free Web Service using `backend/Dockerfile` and `/api/health`.
- **Database:** Neon free PostgreSQL. The backend's `DatabaseUrlEnvironmentPostProcessor` accepts native `postgres://` or `postgresql://` URLs and converts them to JDBC URLs.
- **AI:** optional. Leave `AI_ENABLED=false` initially; everything core works. Enable later with your own OpenAI-compatible key.

### Render Blueprint note

`render.yaml` is now **backend-only** and expects an external PostgreSQL database (Neon recommended). It no longer provisions a Render database or static frontend. When you create the Blueprint, Render prompts for the `sync: false` values (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `APP_CORS_ALLOWED_ORIGINS`, optional admin/AI values). `APP_JWT_SECRET` is generated automatically.

You can also create the Render web service manually — see Option B below.

---

## 2. Phase 1 — Deploy GitHub Pages + Render + Neon

### 2.0 Local pre-flight (already passing, rerun after changes)

```bash
cd /root/javaPrep
# Frontend
cd frontend && npm test && npm run build && cd ..
# Backend (requires local PostgreSQL; set TEST_DB_* if different)
cd backend && mvn -B verify && cd ..
```

Acceptance: 92 local backend tests + frontend 12 tests pass; Testcontainers IT runs in CI. CI also verifies the GitHub Pages subpath build (`VITE_BASE_PATH=/javaPrep/`) and both Docker images.

### 2.1 Create the database (Neon)

1. Create a Neon account and a new project (PostgreSQL 17 or newer). Pick a region close to your Render region to reduce query latency. The default database name `neondb` is fine; a database named `academy` also works — use whichever name appears in your connection details.
2. In Neon → **Connect** (or **Connection Details**), choose the **direct** endpoint, not the pooled endpoint. Copy the connection string. It looks like:
   `postgresql://neondb_owner:<password>@ep-xxxx.us-east-2.aws.neon.tech/neondb?sslmode=require`
   The direct host does not contain `-pooler`; that is what you want for the first Flyway migration.
3. Extract four values for Render:
   - **host:** `ep-xxxx.us-east-2.aws.neon.tech` (no `postgresql://`, no credentials, no `-pooler` for first boot)
   - **database:** `neondb` (or your chosen database)
   - **username:** e.g. `neondb_owner`
   - **password:** the Neon role password (keep exact characters; no quotes)
4. Build the Render `DB_URL` without embedding the password, so special characters do not need URL-encoding:
   `jdbc:postgresql://<host>/<database>?sslmode=require`
   Example: `jdbc:postgresql://ep-xxxx.us-east-2.aws.neon.tech/neondb?sslmode=require`
5. Set on Render:
   - `DB_URL` = that `jdbc:postgresql://...` URL
   - `DB_USERNAME` = Neon role
   - `DB_PASSWORD` = Neon password
6. Optional after the first successful deploy/migration: you may switch the host in `DB_URL` to Neon's pooled hostname (includes `-pooler`) if you want connection pooling. The app's Hikari pool is deliberately small (`DB_POOL_MAX=5` in prod), so the direct URL is also fine.

**Alternative:** Render Postgres also works. Create it, then set `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` the same way using Render's external/internal connection details. Free database retention/backup rules differ by provider — enable backups where available.

### 2.2 Deploy the backend on Render

#### Option A — Blueprint (`render.yaml`, recommended)

1. Make sure the latest `main` is pushed to GitHub (already done).
2. Render Dashboard → **New → Blueprint** → select `SacVarg/javaPrep`.
3. When prompted, fill the `sync: false` values:
   - `DB_URL`: `jdbc:postgresql://<neon-host>/<database>?sslmode=require`
   - `DB_USERNAME`: Neon role
   - `DB_PASSWORD`: Neon password
   - `APP_CORS_ALLOWED_ORIGINS`: temporarily `https://placeholder.github.io`; update to your real GitHub Pages origin in step 2.4 (`https://<github-username>.github.io`, no repo path; required — `prod` fails fast if blank)
   - `APP_BOOTSTRAP_ADMIN_EMAIL` / `APP_BOOTSTRAP_ADMIN_PASSWORD` (optional; creates/synchronizes the admin on startup, password 8+ chars with letter and number; changing email deactivates the old bootstrap admin)
   - `AI_API_KEY`: leave blank
4. `APP_JWT_SECRET` is generated by the Blueprint. Do not reuse local/test secrets.
5. Choose the free plan if prompted and create the service. Wait for deploy + health check to pass. The backend container caps the JVM heap at 60% of the container limit so it fits Render's 512 MB free instance.

#### Option B — Manual Render service

1. **New → Web Service** → connect the GitHub repo.
2. Runtime: **Docker**; Root directory: `backend`; Dockerfile path: `./backend/Dockerfile` (Render paths are relative to repo root).
3. Health check path: `/api/health`.
4. Add environment variables:

| Variable | Value |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | `prod` |
| `DB_URL` | `jdbc:postgresql://<neon-host>/<database>?sslmode=require` (or a `postgresql://...` URL) |
| `DB_USERNAME` | database role |
| `DB_PASSWORD` | database password |
| `APP_JWT_SECRET` | `openssl rand -base64 48` output (32+ bytes required) |
| `APP_CORS_ALLOWED_ORIGINS` | `https://<github-username>.github.io` (exact origin, no repository path, no trailing slash) |
| `APP_SEED_ENABLED` | `true` |
| `APP_BOOTSTRAP_ADMIN_EMAIL` | your admin email (first deploy only) |
| `APP_BOOTSTRAP_ADMIN_PASSWORD` | strong 8+ char letter+number password |
| `AI_ENABLED` | `false` for now |
| `PORT` | Render injects this; leave unset or `8080` |

Never set `SPRING_PROFILES_ACTIVE=local` in production — `prod` fails fast if required variables are missing, while `local` contains development fallbacks.

5. Deploy and watch logs for Flyway migration + seed:
   `Content seed complete in ...: 186 questions, 19 coding problems, 10 SQL exercises, 8 system design problems, 12 scenarios, 44 resources...`
   Verify:
   ```bash
   curl -s https://<api-service>.onrender.com/api/health
   curl -s https://<api-service>.onrender.com/actuator/health
   curl -s -o /dev/null -w '%{http_code}\n' https://<api-service>.onrender.com/swagger-ui.html
   ```
   Expected: health `UP`; DB health `UP` (details are hidden by config); Swagger `200`.

### 2.3 Deploy the frontend to GitHub Pages

1. Make sure the GitHub repository is **public** (required for GitHub Pages on free accounts).
2. GitHub → **Settings → Pages → Build and deployment → Source** = **GitHub Actions**.
3. GitHub → **Settings → Secrets and variables → Actions → Variables → New repository variable**:
   - Name: `VITE_API_BASE_URL`
   - Value: `https://<api-service>.onrender.com`
   - No `/api` suffix and no trailing slash. This is public build configuration, not a secret; keep it in repository variables, not in the repo files.
4. `.github/workflows/pages.yml` builds and deploys the SPA:
   - Triggers on pushes to `main` that touch `frontend/**` or the workflow, plus manual **Actions → Deploy frontend to GitHub Pages → Run workflow**.
   - Sets `VITE_BASE_PATH=/${{ github.event.repository.name }}/` (for this repo `/javaPrep/`).
   - Runs `npm test`, builds with `npm run build`, copies `dist/index.html` to `dist/404.html` for SPA deep-link fallback, and adds `dist/.nojekyll`.
   - Uses `actions/configure-pages@v6`, `actions/upload-pages-artifact@v5`, `actions/deploy-pages@v5`.
   - The workflow is skipped until the `VITE_API_BASE_URL` repository variable exists; add it first, then run the workflow.
5. Open the Pages site: `https://<github-username>.github.io/<repo>/` — for this repo `https://sacvarg.github.io/javaPrep/`.
6. Verify a hard refresh on `/javaPrep/questions`, `/javaPrep/coding/...`, `/javaPrep/roadmaps/...` loads the SPA (GitHub Pages serves `404.html`; React Router's `basename` strips `/javaPrep`).
7. Vite embeds `VITE_API_BASE_URL` at **build time**; if the Render URL changes, update the repository variable and re-run the workflow.

> **Cloudflare Pages alternative:** if you prefer Cloudflare instead of GitHub Pages, the previous `frontend/public/_redirects`, `_headers`, and `frontend/wrangler.toml` are still in the repo. Connect the repo with root directory `frontend`, build command `npm ci --no-audit --no-fund && npm run build`, output `dist`, and variable `VITE_API_BASE_URL=https://<api-service>.onrender.com`; then set Render `APP_CORS_ALLOWED_ORIGINS=https://<project>.pages.dev`.

### 2.4 Connect CORS (required)

1. The GitHub Pages frontend origin is `https://<github-username>.github.io` — for this repo `https://sacvarg.github.io`. Do **not** include `/javaPrep/` or a trailing slash.
2. In Render → `java-prep-api` → Environment, set:
   `APP_CORS_ALLOWED_ORIGINS=https://sacvarg.github.io`
3. Save/restart the backend. CORS is an exact-origin allowlist in `SecurityConfig` — wildcards are not supported. If you also deploy Cloudflare Pages or add a custom domain, comma-separate each exact origin (e.g. `https://sacvarg.github.io,https://interview.yourdomain.com`).
4. Do **not** put a trailing slash or path in `APP_CORS_ALLOWED_ORIGINS`.

### 2.5 First production login & admin

1. Open `https://sacvarg.github.io/javaPrep/` and log in with the bootstrap admin (public registration is disabled).
2. If you set bootstrap admin envs, log in at `/login`; the **Admin Console** appears in the sidebar for `ADMIN`.
3. Verify `/admin`: AI Provider status shows unavailable (expected without key), Resource Ingestion shows SSRF guard errors on bad URLs (e.g. `http://127.0.0.1/`), and jobs load.
4. Optionally remove `APP_BOOTSTRAP_ADMIN_PASSWORD` from Render env once you no longer want env-managed credentials (the account persists; leaving it set means each restart re-applies the configured password). Keep the password in a password manager.

### 2.6 Production acceptance checklist

- [ ] GitHub Pages deployment workflow succeeded; `https://sacvarg.github.io/javaPrep/` loads and a hard refresh on `/javaPrep/questions/...` returns the SPA (not GitHub's 404 page).
- [ ] Render logs show Flyway applied `V1` and seed content loaded; no startup errors.
- [ ] `GET /api/health` and `/actuator/health` return `UP`.
- [ ] Browser Network tab shows API calls to `https://<api-service>.onrender.com/api/...` with no CORS errors (Render `APP_CORS_ALLOWED_ORIGINS` is `https://sacvarg.github.io` without the repo path).
- [ ] Login with the bootstrap admin or an admin-created username works; the login page has no public registration link or account-info section; first request after Render free-tier idle may take 30–60 s (cold start) — retry if needed.
- [ ] Question list/detail, coding problem, SQL exercise, system design, scenario, mock interview (rule-based), revision due, roadmap creation and search work.
- [ ] `VITE_API_BASE_URL` repository variable has no trailing slash and no `/api` suffix.
- [ ] `/admin` only works for ADMIN; a normal `USER` gets the access-denied screen and backend returns 403.
- [ ] Secrets exist only in provider dashboards; repository has no `.env` or tokens.
- [ ] Optional custom domain: configure it in GitHub Pages, add `https://<custom-domain>` to `APP_CORS_ALLOWED_ORIGINS` (origin only), and restart the backend.

### 2.7 Operations on free tiers

- Render free web services sleep after idle; keep health checks reasonable and expect cold starts.
- Enable database backups/PITR if available; free-tier retention can be limited.
- Monitor Render logs and `ai_usage`/`audit_logs` periodically.
- To roll back: Render → deploys → rollback; GitHub Pages → re-run an earlier successful deployment workflow (or revert the commit and push). Database migrations are forward-only; take a dump before future schema changes.
- Rotate `APP_JWT_SECRET` by updating Render env (invalidates all existing sessions).

---

## 3. Phase 2 — Close code limitations that need no external credentials

These can be implemented and tested in this repository immediately. Pick items in priority order.

### 3.1 Docker image verification (CI already added)

`.github/workflows/ci.yml` now has a `containers` job that builds both Dockerfiles on every push, and GitHub Actions are bumped to their current major versions. This validates Dockerfile builds without needing a local Docker daemon.
- **Still worth doing:** pull and run locally once Docker is available (`cp .env.example .env`, fill secrets, `docker compose up --build -d`), then check `http://localhost:3000` and `/api/health`.
- **Acceptance:** all three CI jobs green; container job fails if either image stops building.

### 3.2 Authentication hardening

Current gaps: no email verification, password reset, refresh-token rotation or token revocation on password change.

Suggested implementation:
1. Add Flyway migration `V2__auth_tokens.sql` with:
   - `refresh_tokens(id, user_id, token_hash, family_id, expires_at, revoked_at, replaced_by, created_at, ip, user_agent)`
   - `auth_action_tokens(id, user_id, purpose EMAIL_VERIFY|PASSWORD_RESET, token_hash, expires_at, used_at, created_at)`
2. Shorten access JWT lifetime (e.g. 15 min) and add `POST /api/auth/refresh` returning rotated access+refresh tokens; store refresh token hash only, rotate on every use, revoke family on reuse detection.
3. Add `POST /api/auth/logout` (revoke supplied refresh token/family) and `POST /api/auth/change-password` revoking all refresh tokens for the user (add `token_version` claim or check active tokens in filter if immediate access-token invalidation is required).
4. Add password reset/email verification endpoints and an `EmailSender` abstraction: log-only/local implementation by default, SMTP/Resend/SendGrid implementation configured by env in production. Do not store plaintext tokens; hash with SHA-256, single use, short expiry (15–30 min).
5. Frontend: forgot-password/register-verification pages, refresh-on-401 flow (single-flight refresh, avoid loops), logout calls backend.
6. Tests: token rotation, reuse detection, expired/revoked tokens, password change revocation, rate limits on reset requests, integration flow.

**Needs external credentials only for real email delivery.** Everything can be built/tested with the log-only sender first.

### 3.3 Shared rate limiting

Current limiter is per-instance in memory; fine for one Render instance, not for horizontal scaling or restarts.

Options:
- **Postgres-backed limiter (no new infra):** migration for `rate_limit_buckets(key, window_start, count)` with atomic upsert; use for auth and ingestion. Works across instances and restarts; keep it cheap/cleanup old rows.
- **Redis (Upstash free tier / Render Redis):** atomic fixed/sliding window with `INCR` + `EXPIRE`; add env `REDIS_URL` and fall back to in-memory only for local dev.
- Keep forwarded-header IP handling behind a trusted proxy; verify `X-Forwarded-For` parsing does not let clients spoof IPs when not behind a proxy.
- Add tests for concurrent requests, window rollover and limits; document new envs in `.env.example`/`docs/DEPLOYMENT.md`.

### 3.4 Asynchronous ingestion and AI work

Current ingestion/AI calls run synchronously with timeouts. For production resilience:
1. Add a durable job table (or reuse `resource_ingestion_jobs` with statuses `QUEUED|RUNNING|COMPLETED|FAILED`) and a bounded worker (`@Scheduled` or `ThreadPoolTaskExecutor`) that claims jobs atomically (`FOR UPDATE SKIP LOCKED`).
2. Change `POST /api/admin/resources/ingest` to enqueue and return `202`/job ID; add `GET /api/admin/resources/jobs/{id}` polling; frontend polls until completed/failed.
3. For AI evaluation/chat, either keep synchronous with strict timeout or enqueue evaluation when answer is submitted and poll/stream result. Persist usage/quota reservation before calling provider to avoid overspend on retries.
4. Ensure SSRF validation still runs in the worker; never trust previously validated URLs after redirects/requeues.
5. Tests: idempotent enqueue, crash recovery/claim, retry limits, backoff, failed job persistence.

### 3.5 Frontend performance and test depth

- **Lazy-load Monaco:** dynamic-import `CodingProblemPage`/`SqlPage` routes and load Monaco only inside the editor component; currently the ~3.9 MB Monaco chunk is separate but the initial app still imports `./monaco` in `main.tsx`. Target initial JS well below 250 KB gzip.
- **Add page tests:** mock `api()` and test Dashboard render, Questions filtering/pagination, QuestionDetail answer tabs + attempt submit, CodingProblem hint/solution reveal, Mock interview flow, Admin non-admin guard, Search URL params.
- **Accessibility:** keyboard navigation for sidebar/mobile drawer, focus rings, dialog/aria labels for toasts/errors, color contrast in both themes.
- **Remove empty catch/console noise** if any appears while adding tests; run `npm run build` and fix warnings.

### 3.6 AI provider validation without a live key

Add a contract test using a local mock OpenAI-compatible HTTP server (e.g. JDK `HttpServer`) that returns valid JSON and malformed JSON. Assert:
- strict JSON validation rejects malformed responses (no fabricated scores),
- `ai_usage` records success/failure,
- quota exceeded returns 429 `AI_LIMIT_REACHED`,
- missing config returns 409 `AI_NOT_CONFIGURED`,
- provider 5xx returns 502 `AI_PROVIDER_ERROR` without leaking the key.
Then, when you have a real key, run a manual smoke in Render with `AI_ENABLED=true`, `AI_API_KEY=...`, modest `AI_DAILY_REQUEST_LIMIT`, verify assistant chat and AI mock interview, then decide whether to keep it enabled.

### 3.7 Content expansion (186 → 250–300+ questions)

Use `docs/CONTENT_GUIDELINES.md`; do not pad with duplicates. Suggested batches:
1. Core Java / JVM / concurrency (add depth on memory model, GC collectors, virtual threads, structured concurrency, CompletableFuture failure modes).
2. Spring Boot / Security / transactions (proxy pitfalls, validation, OAuth2 resource server, test slices).
3. Database/JPA (locking, isolation anomalies, indexing, N+1 detection, migration strategies).
4. Kafka/Redis/microservices (consumer rebalance, idempotency, outbox, saga, cache stampede, observability).
5. System design HLD/LLD, production incidents, SQL and coding problems (aim for balanced difficulty mix).

Workflow per batch:
- Edit YAML under `backend/src/main/resources/seed/`.
- Keep enum values exact (`EASY|MEDIUM|HARD|EXPERT`, etc.); quote scalars containing `: `.
- Restart/seed against a scratch PostgreSQL database or run tests to validate; verify no duplicate slugs and all 3 answer formats exist.
- Update actual counts in `README.md`, `docs/DATABASE.md`, `docs/PROJECT_PROGRESS.md`, and the seeder log assertion if any.
- Optionally add a seed validation test that fails on missing quick/detailed/realWorld/followups or duplicate slugs.

### 3.8 Practice content without execution (implemented)

Coding Practice and SQL exercises are intentionally static learning content with no execution anywhere:

- **Java (Coding Practice):** each problem has a full statement, I/O requirements, example, constraints, starter code, hints, complexity, edge cases and sample test cases, plus an expandable **View Solution** showing the complete Java solution, approach and explanation. Learners edit a local draft (persisted in `localStorage`) and compare with the reference solution; they record progress with self-assessment. There is no run endpoint, runner client, sandbox, harness or execution configuration.
- **SQL Practice:** each exercise has a problem statement, schema, sample records, expected result, hint and an expandable **View SQL Answer** with the reference query and explanation. No SQL is executed in the browser or backend, and no database credentials are exposed.
- Do not reintroduce an execution service, sandbox, in-process compiler/interpreter or browser database engine; keep progress in existing progress/self-assessed attempt records and keep the reference content accurate by verifying seed solutions offline whenever it changes.
---

## 4. Phase 3 — Optional hardening and observability

- Structured JSON logs with request IDs; avoid logging tokens, passwords or full answer content where sensitive.
- Add readiness/liveness distinctions if moving beyond Render's health check; expose metrics only behind auth or a private endpoint.
- Add audit log review queries and admin actions for deleting abusive resources/users.
- Dependency scanning (Dependabot/Renovate) and secret scanning; pin GitHub Actions by tag/SHA policy.
- Backup restore drill: dump database, restore into a scratch instance, boot backend against it.
- Load test read-heavy endpoints; consider caching subjects/questions with ETags or short TTL only if measurements justify it.

---

## 5. Recommended execution order

| Order | Task | Who can do it | Done when |
| --- | --- | --- | --- |
| 1 | GitHub Pages + Render + Neon deploy (Phase 1) | You (provider accounts) | GitHub Pages URL loads, API health UP, CORS clean, admin works |
| 2 | Bootstrap admin removal, backups, monitoring | You | Admin persists, DB backup verified, alerts/log review set |
| 3 | Auth hardening (3.2) | Can be implemented here | Refresh/logout/reset tests pass; old tokens revoked on password change |
| 4 | Shared rate limiting (3.3) | Can be implemented here | Test proves limits hold across two app instances |
| 5 | Async ingestion/AI jobs (3.4) | Can be implemented here | API returns job ID, worker completes/fails durably |
| 6 | Frontend lazy Monaco + page tests + a11y (3.5) | Can be implemented here | Initial bundle drops; page tests pass |
| 7 | AI mock-provider tests (3.6), then live key validation | Tests here; live key by you | Malformed JSON rejected; live chat/mock verified |
| 8 | Content expansion (3.7) | Can be drafted here, reviewed by you | Target counts reached with quality checklist |
| 9 | Keep practice content static and verified offline (3.8) | Can be implemented here | No execution dependency exists; seed solutions remain verified |
