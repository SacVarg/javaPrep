# Deployment

The recommended free-tier stack is **GitHub Pages** (frontend), **Render** (backend Docker web service) and **Neon** (PostgreSQL database). Cloudflare Pages configuration is still included as an alternative frontend host, and Docker Compose remains available for local production-style testing. No AI credentials are required.

> **Verification status:** the live Render backend and GitHub Pages frontend have been deployed for this repository and verified from the development environment (health `UP`, disabled registration `403`, and CI builds/tests). Flyway migrations (including `V7__answer_consolidation.sql`) run automatically on backend deploy, and SQL Practice executes in the browser with PGlite so it needs no additional server/database configuration. Answer consolidation is applied safely to existing production questions by an admin in **Admin Console → Answer Consolidation** (preview → inspect → apply, with full rollback). The separate hardened sandbox runner is **not** deployed on the free-tier blueprint, so Coding Practice (including the Java Playground tab) Run Code intentionally reports `UNAVAILABLE` there; see [sandbox/README.md](../sandbox/README.md) for an optional hardened deployment. Follow the steps below and re-check the health endpoint after any configuration change.

## Required production environment

The `prod` Spring profile has no defaults and fails fast if any of these are missing:

| Variable | Example | Notes |
| --- | --- | --- |
| `DB_URL` | `postgresql://user:pass@host/db?sslmode=require` or `jdbc:postgresql://host/db?sslmode=require` | `postgres://` and `postgresql://` are normalized to JDBC automatically |
| `DB_USERNAME` | `academy` | |
| `DB_PASSWORD` | (secret) | |
| `APP_JWT_SECRET` | 32+ random bytes | `openssl rand -base64 48` |
| `APP_CORS_ALLOWED_ORIGINS` | `https://sacvarg.github.io` | comma-separated origins, no trailing slash, **no repository path** |

Strongly recommended:

- `APP_BOOTSTRAP_ADMIN_EMAIL` / `APP_BOOTSTRAP_ADMIN_PASSWORD` — create or synchronize the admin for the Admin Console (both must be set). Password: 8+ chars with a letter and a number. Changing either value and restarting updates the account; changing the email creates/activates the new admin and deactivates the previous bootstrap ADMIN so old credentials stop working. Removing the password variable leaves the existing account untouched.
- `APP_SEED_ENABLED=true` — load curriculum on first boot (idempotent).
- `APP_REGISTRATION_ENABLED` defaults to `false` and the blueprint sets it explicitly to `false`: public account creation is disabled and the login page has no signup/account-info section. Admins create username/password users in **Admin Console → Users**. Set `true` only if you deliberately want self-registration.
- `AI_ENABLED=false` unless you also set `AI_API_KEY`, `AI_BASE_URL`, `AI_MODEL`. With AI disabled, assistant endpoints return 409 with a clear message and mock interviews use rule-based evaluation.
- `PLAYGROUND_RUNNER_ENABLED=false` by default. Coding Practice editing/solutions (including custom stdin/expected-output panels), the embedded Java Playground tab, samples, hints and sample solutions work without it, and Run Code returns a clear `UNAVAILABLE` result with no unsafe in-process fallback. To enable real Java execution for both interfaces, deploy the separate hardened runner from `sandbox/` and set `PLAYGROUND_RUNNER_ENABLED=true`, `PLAYGROUND_RUNNER_URL=https://<private-runner-ingress>` and `PLAYGROUND_RUNNER_TOKEN=<shared secret, 16+ chars>`; optionally tune `PLAYGROUND_RUN_TIMEOUT_SECONDS` (default 5, clamped 1–30), `PLAYGROUND_RUNNER_CONNECT_TIMEOUT_SECONDS` (default 3), `PLAYGROUND_RUNNER_REQUEST_TIMEOUT_SECONDS` (default 30, automatically raised to at least run-timeout + 15s in the client), and `PLAYGROUND_MAX_CODE_CHARS` / `PLAYGROUND_MAX_STDIN_CHARS` (default 20,000). The client requires HTTPS for non-loopback hosts, refuses redirects, and never compiles or executes code inside the API. Do not flip the flag until the runner is deployed, reachable and authenticated (health check plus an authenticated `/run` smoke test). See [sandbox/README.md](../sandbox/README.md) for the required container/runtime isolation, private network topology, and why Render cannot safely host the runner itself.
- SQL Practice sandboxing needs **no** environment variables or database configuration: each run creates an isolated in-memory PGlite database in the learner's browser containing only that exercise's sample schema/data. Never replace this with production `DB_*`/Neon credentials.

Never commit `.env` or real secrets. See `.env.example` for the full list.

## Option A — Docker Compose (single host or local production test)

```bash
cp .env.example .env
# edit .env: set DB_PASSWORD, APP_JWT_SECRET, optionally admin/AI
docker compose up --build -d
```

- Frontend: http://localhost:3000 (nginx serves the SPA and proxies `/api` to the backend container).
- Backend: http://localhost:8080 (also reachable through the frontend origin).
- Postgres: internal `db` service with a named volume; port 5432 is exposed for convenience — remove that mapping on a public host.

The frontend image takes `VITE_API_BASE_URL` as a build arg. Leave it empty for same-origin proxying (compose default); set it to the API origin for split hosting.

## Production data maintenance (answer consolidation and cleanup)

No manual SQL is required for the new answer-consolidation feature. After the backend deploys (Flyway applies `V7__answer_consolidation.sql` automatically):

1. Sign in as an admin and open **Admin Console → Answer Consolidation**.
2. Click **Preview consolidation**. This is read-only and shows exactly which existing database questions (including ingested/edited ones) have duplicate Interview-ready / Detailed technical / Real-world sections, with before/after diffs and character savings. Seeded questions with distinct sections are left untouched.
3. Click **Inspect preview** to review diffs, then **Apply consolidation**. Originals are snapshotted first; the plan is rejected if the bank changed after preview (refresh and review again).
4. Applied runs remain listed with preserved originals. Use **Roll back** at any time to restore every original section (questions updated by a newer consolidation run are skipped and reported).
5. The existing **Bank Cleanup** tab remains available for duplicate question archiving and confident category corrections, with its own preview/apply/restore/reverse workflow and audit history.

## Optional — separate Java sandbox runner (Coding Practice + embedded Java Playground)

Both coding interfaces use the same backend proxy (`CodeExecutionService` → `SandboxRunnerClient`); the frontend never calls the runner and never receives `PLAYGROUND_RUNNER_TOKEN`. Complete these steps only after choosing a host that can enforce kernel isolation and deny outbound network access for submitted programs:

1. Build `sandbox/Dockerfile` and run it with a strong `RUNNER_TOKEN` (16+ chars; `RUNNER_MAX_PROCESSES` defaults to 32, compile timeout 10s, max execution timeout 5s, 64 KiB output cap).
2. Deploy on a sandbox-capable runtime — for example GKE Standard with a gVisor (`runsc`) node pool plus Dataplane V2 Kubernetes NetworkPolicy, or another gVisor/Kata/microVM platform. Do not deploy it as a normal Render web/private service: Render does not provide per-request kernel isolation, and a private service can still make outbound connections.
3. Enforce all of: non-root UID 10001, read-only root filesystem, writable `emptyDir`/tmpfs mounted only at `/tmp` with a size limit, `allowPrivilegeEscalation: false`, `capabilities.drop: [ALL]`, `seccompProfile: RuntimeDefault`, CPU/memory requests+limits, PID limit, and a default-deny ingress/egress NetworkPolicy that allows ingress only from the backend/ingress and denies all egress (including DNS/internet) from the runner pod.
4. Put a TLS ingress in front of the runner (private/internal endpoint or a TLS endpoint restricted to the backend with bearer auth), and expose it to the backend as `PLAYGROUND_RUNNER_URL=https://...` with the same `PLAYGROUND_RUNNER_TOKEN`.
5. Verify from the backend environment:

```bash
curl -fsS "$PLAYGROUND_RUNNER_URL/health"   # {"status":"UP","service":"playground-sandbox"}
curl -fsS -H "Authorization: Bearer $PLAYGROUND_RUNNER_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"language":"JAVA","code":"public class Main { public static void main(String[] a){ System.out.println(\"ok\"); } }","stdin":""}' \
  "$PLAYGROUND_RUNNER_URL/run"
```

6. Only after both checks pass, set `PLAYGROUND_RUNNER_ENABLED=true` on the backend and redeploy. Leave it `false` otherwise; both interfaces then return `UNAVAILABLE` and no code is executed. The repository's `render.yaml` intentionally keeps it `false`.
7. Verify end-to-end from the deployed site: Coding Practice → Run Code (seeded cases), Coding Practice → Custom input run with stdin and optional expected output, and Coding Practice → Java Playground tab → Run Code. Confirm compile/runtime errors, timing and Passed/Failed results are returned; then test `POST /api/playground/run` if you need the legacy API. If the runner is unreachable, the UI must show `UNAVAILABLE` and must not return fabricated output.

## Option B — GitHub Pages (frontend) + Render (backend) + Neon (database) — recommended

### 1. Backend and database

1. Push the repository to GitHub.
2. Create a Neon PostgreSQL project and note the **direct** connection details (host, database, user, password). See the Neon note below.
3. In Render: **New → Blueprint**, select the repo. `render.yaml` provisions only `java-prep-api` (Docker service from `backend/Dockerfile`, health check `/api/health`).
4. Provide values for `sync: false` / generated vars when prompted:
   - `DB_URL` = `jdbc:postgresql://<neon-host>/<database>?sslmode=require`
   - `DB_USERNAME` / `DB_PASSWORD` = Neon role credentials
   - `APP_CORS_ALLOWED_ORIGINS` = `https://<github-username>.github.io` — the GitHub Pages **origin only**, not `/javaPrep/`
   - Optional: `APP_BOOTSTRAP_ADMIN_EMAIL`, `APP_BOOTSTRAP_ADMIN_PASSWORD`, `AI_API_KEY`.
   - `APP_JWT_SECRET` is auto-generated by the blueprint.
5. After deploy, verify:

```bash
curl https://<api-service>.onrender.com/api/health
curl https://<api-service>.onrender.com/actuator/health
```

Flyway migrates and the seeder loads content on first start. Free Render services sleep on idle; the first request can take 1–2 minutes and may temporarily return 502 while the instance wakes. The login page warms the backend on load, retries during cold starts and shows a "Waking up server…" status. `.github/workflows/keepalive.yml` also pings `/api/health` every 5 minutes so the free instance stays awake when Actions schedules run on time.

> **Note:** Keep the Neon host direct (no `-pooler`) for the first Flyway migration; you may switch to the pooled host afterwards. `DatabaseUrlEnvironmentPostProcessor` also accepts provider-native `postgres://...` / `postgresql://...` URLs and converts them to JDBC URLs. For detailed Neon/Render steps, see `docs/COMPLETION_GUIDE.md`.

### 2. Frontend with GitHub Pages

1. Confirm the repository is **public** (required for GitHub Pages on free accounts).
2. In GitHub: **Settings → Pages → Build and deployment → Source** = **GitHub Actions**.
3. In GitHub: **Settings → Secrets and variables → Actions → Variables → New repository variable**:
   - Name: `VITE_API_BASE_URL`
   - Value: `https://<api-service>.onrender.com` (no `/api` suffix, no trailing slash)
4. The workflow `.github/workflows/pages.yml` runs on pushes to `main` that touch `frontend/**` (or manually via **Actions → Deploy frontend to GitHub Pages → Run workflow**). It:
   - runs frontend tests,
   - builds with `VITE_BASE_PATH=/<repo>/` (for this repo `/javaPrep/`) and `VITE_API_BASE_URL`,
   - copies `dist/index.html` to `dist/404.html` for client-side deep-link fallback,
   - adds `.nojekyll`,
   - deploys to GitHub Pages.
   The workflow is skipped until the `VITE_API_BASE_URL` repository variable is set.
5. Site URL: `https://<github-username>.github.io/<repo>/` — for this repo: `https://sacvarg.github.io/javaPrep/`.
6. CORS: `APP_CORS_ALLOWED_ORIGINS` on Render must be `https://<github-username>.github.io` (for this repo `https://sacvarg.github.io`) — **not** `https://sacvarg.github.io/javaPrep/`. Save/restart the backend if you need to change it.
7. Vite embeds `VITE_API_BASE_URL` at build time. If the Render URL changes, update the repository variable and re-run the Pages workflow.
8. `frontend/public/_redirects` and `public/_headers` are Cloudflare-specific and unused on GitHub Pages. Deep links work through `404.html`; Vite assets and React Router paths resolve under `/javaPrep/` because `vite.config.ts` reads `VITE_BASE_PATH` and `main.tsx` passes the normalized `BASE_URL` as the Router `basename`.

### 3. First production login

Open `https://<github-username>.github.io/<repo>/` and log in with the bootstrap admin (or an admin-created account); public registration is disabled. Verify the **Admin Console** appears for `ADMIN` only, create normal users under **Users**, and then remove `APP_BOOTSTRAP_ADMIN_PASSWORD` from Render if it was used. In **URL Ingestion**, paste a technical interview page URL to extract existing Q&A pairs, review/edit the imported drafts, approve/publish them into the matching subject/topic, and confirm failed extraction shows an explicit error rather than a false success.

## Option C — Cloudflare Pages (alternative frontend)

The Cloudflare configuration remains in the repo if you prefer it over GitHub Pages.

1. Cloudflare Dashboard → **Workers & Pages → Create → Pages → Connect to Git**, select `SacVarg/javaPrep`.
2. Build settings:
   - Framework preset: Vite (or None)
   - Root directory: `frontend`
   - Build command: `npm ci --no-audit --no-fund && npm run build`
   - Build output directory: `dist`
3. Environment variable (Production and Preview):
   - `VITE_API_BASE_URL` = `https://<api-service>.onrender.com` (no `/api` suffix, no trailing slash)
4. Deploy. `frontend/public/_redirects` provides SPA fallback (`/* /index.html 200`); `frontend/public/_headers` sets basic security headers.
5. Set `APP_CORS_ALLOWED_ORIGINS` on Render to the exact Pages origin, e.g. `https://<project>.pages.dev` (and preview origins you use), then restart the backend.
6. CLI alternative:

```bash
cd frontend
npm ci
VITE_API_BASE_URL="https://<api-service>.onrender.com" npm run build
npx wrangler pages deploy dist --project-name backend-interview-academy
```

(Requires `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID`; not executed in this environment.)

## Neon PostgreSQL notes

1. Create a Neon project and copy the **direct** connection details (host, database, role, password) — not the `-pooler` host — for the first Flyway migration. Choose a Neon region close to your Render region.
2. Build `DB_URL` as `jdbc:postgresql://<neon-host>/<database>?sslmode=require` (or paste the full `postgresql://...` URL; the app adds `jdbc:` automatically).
3. Set `DB_USERNAME` and `DB_PASSWORD` separately to the Neon role credentials so special characters do not need URL-encoding.
4. First boot runs Flyway and seeds content. The direct URL can stay; optionally switch the host to Neon's pooled (`-pooler`) hostname after the first successful deploy. Keep `DB_POOL_MAX` modest (default 5 in prod). Neon free tier scale-to-zero can add a short cold-start delay.

## Production hardening checklist

- Use a unique 48+ byte `APP_JWT_SECRET`; rotate by redeploying (existing tokens become invalid).
- Set `APP_CORS_ALLOWED_ORIGINS` to exact HTTPS origins (no path, no trailing slash).
- Create an admin via bootstrap envs, then optionally unset the password env.
- Keep `AI_ENABLED=false` unless you intend to pay for/allow AI; if enabling, set a modest `AI_DAILY_REQUEST_LIMIT` and monitor `ai_usage`.
- Behind a proxy/load balancer, ensure `X-Forwarded-For`/`X-Forwarded-Proto` are set (Spring `forward-headers-strategy: framework` is enabled). The in-process rate limiter keys on forwarded client IP when present.
- Configure database backups (Neon PITR or Render backups).
- Serve over HTTPS only; frontend and backend providers terminate TLS.
- The backend Docker image runs as a non-root user, includes a health check, and caps the JVM heap at 60% of the container memory limit to fit Render's 512 MB free instance.
- For multi-instance backends, move rate limiting to a shared store (current limiter is per-instance).
- If enabling Java execution for Coding Practice (including the embedded Java Playground tab), deploy the runner as a separate service with the hardening in `sandbox/README.md`: non-root user, read-only rootfs, tmpfs `/tmp`, `--cap-drop ALL`, `--security-opt no-new-privileges`, CPU/memory/PID limits, no network egress for submitted programs, backend-only TLS ingress and bearer authentication. Prefer gVisor/Kata or a microVM per submission for multi-tenant use. Render's free web service (and Render private services generally) cannot provide the kernel isolation plus enforced egress denial required for untrusted code; use a separate sandbox-capable host instead. Keep `PLAYGROUND_RUNNER_ENABLED=false` until deployment, health check and auth smoke test succeed. Never expose the runner directly to the public internet or move compilation/execution into the Spring Boot process. SQL Practice uses browser-side PGlite against isolated in-memory sample data; do not proxy learner SQL to Neon or expose database credentials to the browser.
- Question-bank cleanup is admin-only, deterministic and runs as persistent resumable background jobs in PostgreSQL; keep `APP_SEED_ENABLED=true` so migrations/seeding stay idempotent, and note that seeding preserves existing category corrections made by admins/cleanup across restarts. Optional worker tuning env vars: `CLEANUP_BATCH_SIZE` (default 25), `CLEANUP_PAIR_BATCH_SIZE` (500), `CLEANUP_MAX_BATCHES_PER_TICK` (20), `CLEANUP_POLL_INTERVAL_MS` (1000), `CLEANUP_LEASE_SECONDS` (30) and `CLEANUP_SCHEDULER_ENABLED` (true; disable only for maintenance). On backend restart, expired leases are marked interrupted and unfinished analysis/apply resumes from the last committed batch. The frontend keeps admins signed in through Render wakes/502/503/network outages and only clears the session on HTTP 401.

## CI/CD

`.github/workflows/ci.yml` runs on pushes and pull requests to `main`:

- **backend:** Java 21 + Postgres 17 service, `mvn -B verify` (unit, integration and Testcontainers IT since GitHub runners have Docker), uploads surefire reports.
- **frontend:** Node 22, `npm ci`, `npm test`, `npm run build`, then a second build with a GitHub Pages subpath base to verify asset paths.
- **containers:** builds `backend/Dockerfile` and `frontend/Dockerfile` images to verify container packaging on every push.

`.github/workflows/pages.yml` deploys the frontend to GitHub Pages when `VITE_API_BASE_URL` is configured as a repository variable. Deployment is provider-driven: Render auto-deploys from `main` for its backend service, and GitHub Pages redeploys through its workflow. No deploy tokens are stored in the repository. For detailed Neon/Render/GitHub Pages setup and the limitation remediation roadmap, see `docs/COMPLETION_GUIDE.md`.
