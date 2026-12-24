# Local Setup

## Prerequisites

- Java 21 (OpenJDK/Temurin)
- Maven 3.9+
- Node.js 20+ and npm
- PostgreSQL 15–17 running on `localhost:5432`

## 1. Database

Create two databases (one for dev, one for tests):

```bash
createdb academy
createdb academy_test
```

Default local credentials in `application-local.yml` are `postgres` / `postgres` on `jdbc:postgresql://localhost:5432/academy`. Override with environment variables:

```bash
export DB_URL=jdbc:postgresql://localhost:5432/academy
export DB_USERNAME=postgres
export DB_PASSWORD=postgres
```

Migrations run automatically via Flyway on startup; schema validation is `ddl-auto=validate`.

## 2. Backend

From `backend/`:

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

or build and run the jar:

```bash
mvn -DskipTests package
java -jar target/backend-interview-academy-1.0.0.jar --spring.profiles.active=local
```

Startup logs should show `Started AcademyApplication` and:

```
Content seed complete in ... ms: 186 questions, 19 coding problems, 10 SQL exercises, 8 system design problems, 12 scenarios, 44 resources, ...
```

Default port is `8080` (override with `PORT`). Verify:

```bash
curl http://localhost:8080/api/health
```

### Local configuration reference

| Env var | Local default | Notes |
| --- | --- | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | localhost `academy` / postgres / postgres | prod profile has **no defaults** |
| `APP_JWT_SECRET` | dev-only fallback | min 32 bytes; prod requires explicit value |
| `APP_CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://localhost:4173` | comma-separated |
| `APP_SEED_ENABLED` | `true` | idempotent YAML seed |
| `APP_SEED_ONLY` | `false` | when true, seed then exit (no web server) |
| `APP_REGISTRATION_ENABLED` | `false` | public self-registration is disabled by default; admins create username/password users in Admin Console |
| `APP_AUTH_RATE_LIMIT_PER_MINUTE` | `30` | auth endpoint limit per IP |
| `APP_BOOTSTRAP_ADMIN_EMAIL` / `APP_BOOTSTRAP_ADMIN_PASSWORD` | empty | creates/synchronizes admin when both set (min 8 chars, letter+number); changing email deactivates the previous bootstrap admin |
| `APP_SEED_DEMO_USER_EMAIL` / `APP_SEED_DEMO_USER_PASSWORD` | empty | optional local demo account |
| `AI_ENABLED` | `true` (global switch) | set `false` to hard-disable AI |
| `AI_API_KEY` | empty | optional; leave empty to run without AI |
| `AI_BASE_URL` / `AI_MODEL` | `https://api.openai.com/v1` / `gpt-4o-mini` | OpenAI-compatible endpoint |
| `AI_DAILY_REQUEST_LIMIT` | `40` | per-user daily quota |

## 3. Frontend

From `frontend/`:

```bash
npm install
npm run dev
```

Open http://localhost:5173. Vite proxies `/api` to `http://localhost:8080`. Public registration is disabled by default: sign in with an admin-created account. Set `APP_BOOTSTRAP_ADMIN_EMAIL` / `APP_BOOTSTRAP_ADMIN_PASSWORD` and create normal users from **Admin → Users** (or temporarily opt in with `APP_REGISTRATION_ENABLED=true` for local-only self-signup).

Optional `.env` in `frontend/` (or build-time env):

```bash
VITE_API_BASE_URL=http://localhost:8080
```

Leave empty when using the Vite proxy or same-origin nginx deployment. Set it when the SPA is hosted on a different origin than the API (e.g. GitHub Pages + Render); remember to add the frontend origin (not the `/javaPrep/` path) to `APP_CORS_ALLOWED_ORIGINS`, and set `VITE_BASE_PATH=/javaPrep/` for a GitHub Pages project site.

## 4. Admin access (optional)

Set `APP_BOOTSTRAP_ADMIN_EMAIL` and `APP_BOOTSTRAP_ADMIN_PASSWORD` before starting, then use those credentials on `/login`. These env values are authoritative on startup: changing the password updates the account, and changing the email creates/activates the new admin while deactivating the old bootstrap admin. The Admin Console appears in the sidebar for `ADMIN` users and covers user management (create username/password accounts, activate/deactivate, reset password, delete), URL ingestion that extracts existing Q&A for review/edit/approval/publish, ingestion jobs and optional AI provider settings.

## 5. Tests

Backend (requires PostgreSQL `academy_test`):

```bash
cd backend
mvn verify
```

`AcademyApiIntegrationTest` uses `src/test/resources/application-test.yml` (DB `academy_test`, test-only JWT secret, bootstrap admin `admin@test.local` / `AdminPass123!`, high auth rate limit). Override the DB with `TEST_DB_URL`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` if needed.

The suite is 92 tests: unit tests (JWT, SM-2 scheduling, URL safety, robots parsing, rule-based evaluator, DB URL normalization) and integration tests. `PostgresTestcontainersIT` is a full-stack Testcontainers test disabled automatically when Docker is unavailable (`@Testcontainers(disabledWithoutDocker = true)`); with Docker running it creates a fresh `postgres:17-alpine` database, migrates, seeds and serves an authenticated request. It is skipped in environments without Docker (as in the local verification environment) and has been verified passing in GitHub Actions CI (67 backend tests total there). Testcontainers is pinned to 1.21.4 for compatibility with Docker Engine 29 API requirements.

Frontend:

```bash
cd frontend
npm test        # Vitest + Testing Library
npm run build   # tsc --noEmit && vite build
```

## 6. Smoke test

With the backend running:

```bash
BASE_URL=http://localhost:8080 scripts/smoke-test.sh
```

With `ADMIN_EMAIL` and `ADMIN_PASSWORD` set, it creates smoke users through admin-only account management when public registration is disabled (the default), checks admin/role guards and user-management flows, and exercises the rest of the API. Set `SMOKE_INGEST_URL` to a public page containing interview Q&A to run the extraction → review → publish → delete lifecycle.

## Troubleshooting

- **Backend fails about missing env vars** — you are likely on the `prod` profile (e.g. `SPRING_PROFILES_ACTIVE=prod`). Set `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `APP_JWT_SECRET`, `APP_CORS_ALLOWED_ORIGINS`, or use `local`.
- **Flyway validation error** — schema does not match entities; run against a clean database or apply pending migrations. Do not change applied migrations.
- **CORS error in browser** — add the frontend origin to `APP_CORS_ALLOWED_ORIGINS` and restart.
- **AI assistant returns 409** — expected without `AI_API_KEY`/provider. Core features and rule-based mock interviews still work.
- **No questions in UI** — check `APP_SEED_ENABLED=true` and backend logs for seed errors; ensure the database user can write tables.
