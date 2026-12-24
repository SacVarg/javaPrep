#!/usr/bin/env bash
# End-to-end smoke test against a running backend.
#
# Required: BASE_URL (default http://localhost:8080)
# Optional admin checks (required when public registration is disabled, which is
# the default; the admin then creates the smoke users through the Admin API):
#   ADMIN_EMAIL / ADMIN_PASSWORD  bootstrap or existing ADMIN login; enables
#                                 admin user-management, review-queue and SSRF checks
#   SMOKE_INGEST_URL              a stable public HTML/text URL; enables the full
#                                 URL ingestion -> review -> publish -> delete cycle
#                                 (the backend must be able to fetch it and it must
#                                 not already be imported)
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
STAMP="$(date +%s)"
EMAIL="smoke-$STAMP@example.com"
OTHER_EMAIL="smoke-other-$STAMP@example.com"
PASSWORD="Password123!"
ADMIN_EMAIL="${ADMIN_EMAIL:-}"
ADMIN_PASSWORD="${ADMIN_PASSWORD:-}"
SMOKE_INGEST_URL="${SMOKE_INGEST_URL:-}"

json_get() {
  python3 -c 'import sys,json; d=json.load(sys.stdin); print(eval(sys.argv[1], {"d": d}))' "$1"
}

request_status() {
  local method="$1" url="$2" token="${3:-}" body="${4:-}"
  local args=(-s -o /tmp/academy-smoke.json -w '%{http_code}' -X "$method" "$url")
  if [ -n "$token" ]; then args+=(-H "Authorization: Bearer $token"); fi
  if [ -n "$body" ]; then args+=(-H 'Content-Type: application/json' -d "$body"); fi
  curl "${args[@]}"
}

expect_status() {
  local label="$1" expected="$2" actual="$3"
  if [ "$actual" != "$expected" ]; then
    echo "FAIL $label -> HTTP $actual (expected $expected): $(head -c 400 /tmp/academy-smoke.json)"
    exit 1
  fi
  echo "OK   $label ($actual)"
}

echo "Health: $(curl -sf "$BASE_URL/api/health")"

ADMIN_TOKEN=""
if [ -n "$ADMIN_EMAIL" ] && [ -n "$ADMIN_PASSWORD" ]; then
  ADMIN_LOGIN=$(curl -sf -X POST "$BASE_URL/api/auth/login" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$ADMIN_EMAIL\",\"password\":\"$ADMIN_PASSWORD\"}")
  ADMIN_TOKEN=$(printf '%s' "$ADMIN_LOGIN" | json_get 'd["token"]')
  side_role=$(printf '%s' "$ADMIN_LOGIN" | json_get 'd["user"]["role"]')
  if [ "$side_role" != "ADMIN" ]; then echo "FAIL admin login role=$side_role"; exit 1; fi
  echo "OK   admin login"
fi

# Uses admin-created username/password accounts when public registration is disabled
# (the default); falls back to /api/auth/register only if the backend explicitly enables it.
provision_user() {
  local email="$1" username="$2" display="$3" token_var="$4" id_var="$5"
  local code body
  code=$(curl -s -o /tmp/academy-smoke.json -w '%{http_code}' -X POST "$BASE_URL/api/auth/register" \
    -H 'Content-Type: application/json' \
    -d "{\"email\":\"$email\",\"password\":\"$PASSWORD\",\"displayName\":\"$display\"}")
  if [ "$code" = "201" ]; then
    body=$(cat /tmp/academy-smoke.json)
    printf -v "$token_var" '%s' "$(printf '%s' "$body" | json_get 'd["token"]')"
    printf -v "$id_var" '%s' "$(printf '%s' "$body" | json_get 'd["user"]["id"]')"
    return 0
  fi
  if [ "$code" != "403" ] && [ "$code" != "404" ] && [ "$code" != "405" ]; then
    echo "FAIL provisioning user via registration -> HTTP $code: $(head -c 400 /tmp/academy-smoke.json)"
    exit 1
  fi
  if [ -z "$ADMIN_TOKEN" ]; then
    echo "FAIL public registration is disabled (HTTP $code); set ADMIN_EMAIL and ADMIN_PASSWORD so the admin can create smoke users"
    exit 1
  fi
  code=$(request_status POST "$BASE_URL/api/admin/users" "$ADMIN_TOKEN" \
    "{\"username\":\"$username\",\"password\":\"$PASSWORD\",\"displayName\":\"$display\"}")
  expect_status "admin creates smoke user $username" 201 "$code"
  printf -v "$id_var" '%s' "$(json_get 'd["id"]' < /tmp/academy-smoke.json)"
  body=$(curl -sf -X POST "$BASE_URL/api/auth/login" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$username\",\"password\":\"$PASSWORD\"}")
  printf -v "$token_var" '%s' "$(printf '%s' "$body" | json_get 'd["token"]')"
}

provision_user "$EMAIL" "smoke$STAMP" "Smoke Tester" TOKEN SMOKE_USER_ID
AUTH="Authorization: Bearer $TOKEN"

check() {
  local path="$1"
  local code
  code=$(curl -s -o /tmp/academy-smoke.json -w '%{http_code}' -H "$AUTH" "$BASE_URL$path")
  if [ "$code" != "200" ]; then
    echo "FAIL $path -> HTTP $code: $(head -c 200 /tmp/academy-smoke.json)"
    exit 1
  fi
  echo "OK   $path"
}

check "/api/auth/me"
check "/api/subjects"
check "/api/questions?size=2"
check "/api/coding/problems?size=2"
check "/api/sql-exercises"
check "/api/system-design"
check "/api/scenarios?size=2"
check "/api/resources"
check "/api/revision/due"
check "/api/roadmaps"
check "/api/bookmarks"
check "/api/notes"
check "/api/dashboard"
check "/api/analytics?days=7"
check "/api/search?q=volatile"
check "/api/ai/status"

QUESTION_ID=$(curl -sf -H "$AUTH" "$BASE_URL/api/questions?size=1" | json_get 'd["content"][0]["id"]')
curl -sf -X POST "$BASE_URL/api/questions/$QUESTION_ID/attempt" -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"rating":4,"confidence":4,"answerText":"Smoke answer","timeSpentSeconds":30}' >/dev/null
echo "OK   attempt recording"

curl -sf -X POST "$BASE_URL/api/bookmarks" -H "$AUTH" -H 'Content-Type: application/json' \
  -d "{\"entityType\":\"QUESTION\",\"entityId\":$QUESTION_ID}" >/dev/null
curl -sf -X PUT "$BASE_URL/api/notes" -H "$AUTH" -H 'Content-Type: application/json' \
  -d "{\"entityType\":\"QUESTION\",\"entityId\":$QUESTION_ID,\"content\":\"Smoke note $STAMP\"}" >/dev/null
echo "OK   bookmark and note saved"

# --- Per-user isolation -----------------------------------------------------
provision_user "$OTHER_EMAIL" "smokeother$STAMP" "Other Tester" OTHER_TOKEN OTHER_USER_ID
OTHER_BOOKMARKS=$(curl -sf -H "Authorization: Bearer $OTHER_TOKEN" "$BASE_URL/api/bookmarks" | json_get 'd["totalElements"]')
OTHER_NOTES=$(curl -sf -H "Authorization: Bearer $OTHER_TOKEN" "$BASE_URL/api/notes" | json_get 'd["totalElements"]')
if [ "$OTHER_BOOKMARKS" != "0" ] || [ "$OTHER_NOTES" != "0" ]; then
  echo "FAIL isolation: other user sees bookmarks=$OTHER_BOOKMARKS notes=$OTHER_NOTES"
  exit 1
fi
echo "OK   per-user bookmarks/notes isolated"

# --- Public non-admin guard -------------------------------------------------
code=$(request_status GET "$BASE_URL/api/admin/users" "$OTHER_TOKEN")
expect_status "normal user blocked from admin users" 403 "$code"
code=$(request_status GET "$BASE_URL/api/admin/questions" "$OTHER_TOKEN")
expect_status "normal user blocked from admin review queue" 403 "$code"
code=$(request_status GET "$BASE_URL/api/admin/resources/jobs" "$OTHER_TOKEN")
expect_status "normal user blocked from admin ingestion jobs" 403 "$code"

# --- Admin flow (optional credentials) --------------------------------------
if [ -n "$ADMIN_TOKEN" ]; then

  USERNAME="smokeuser$STAMP"
  code=$(request_status POST "$BASE_URL/api/admin/users" "$ADMIN_TOKEN" \
    "{\"username\":\"$USERNAME\",\"password\":\"TempPass123\",\"displayName\":\"Smoke Managed User\"}")
  expect_status "admin creates username/password user" 201 "$code"
  NEW_USER_ID=$(json_get 'd["id"]' < /tmp/academy-smoke.json)

  NEW_LOGIN=$(curl -sf -X POST "$BASE_URL/api/auth/login" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$USERNAME\",\"password\":\"TempPass123\"}")
  NEW_TOKEN=$(printf '%s' "$NEW_LOGIN" | json_get 'd["token"]')
  NEW_ROLE=$(printf '%s' "$NEW_LOGIN" | json_get 'd["user"]["role"]')
  if [ "$NEW_ROLE" != "USER" ]; then echo "FAIL created user role=$NEW_ROLE"; exit 1; fi
  echo "OK   admin-created user logs in by username"

  code=$(request_status GET "$BASE_URL/api/admin/users" "$NEW_TOKEN")
  expect_status "admin-created user cannot access admin APIs" 403 "$code"

  code=$(request_status POST "$BASE_URL/api/admin/users/$NEW_USER_ID/reset-password" "$ADMIN_TOKEN" \
    '{"newPassword":"ResetPass456"}')
  expect_status "admin resets user password" 200 "$code"
  code=$(request_status POST "$BASE_URL/api/auth/login" "" \
    "{\"email\":\"$USERNAME\",\"password\":\"ResetPass456\"}")
  expect_status "user logs in with reset password" 200 "$code"

  code=$(request_status PATCH "$BASE_URL/api/admin/users/$NEW_USER_ID/active" "$ADMIN_TOKEN" '{"active":false}')
  expect_status "admin deactivates user" 200 "$code"
  code=$(request_status POST "$BASE_URL/api/auth/login" "" \
    "{\"email\":\"$USERNAME\",\"password\":\"ResetPass456\"}")
  expect_status "deactivated user login rejected" 403 "$code"
  code=$(request_status PATCH "$BASE_URL/api/admin/users/$NEW_USER_ID/active" "$ADMIN_TOKEN" '{"active":true}')
  expect_status "admin reactivates user" 200 "$code"

  # SSRF guard and admin review queue endpoint
  code=$(request_status POST "$BASE_URL/api/admin/resources/ingest" "$ADMIN_TOKEN" '{"url":"http://127.0.0.1/secret"}')
  expect_status "SSRF loopback URL rejected" 400 "$code"
  code=$(request_status GET "$BASE_URL/api/admin/questions/status-counts" "$ADMIN_TOKEN")
  expect_status "admin question status counts" 200 "$code"

  # Manual resource creation is public after admin creation
  RESOURCE_URL="https://example.com/smoke-resource-$STAMP"
  code=$(request_status POST "$BASE_URL/api/admin/resources" "$ADMIN_TOKEN" \
    "{\"url\":\"$RESOURCE_URL\",\"title\":\"Smoke resource $STAMP\",\"summary\":\"Smoke test manual resource\",\"sourceType\":\"EDUCATIONAL\"}")
  expect_status "admin creates manual resource" 201 "$code"
  code=$(request_status GET "$BASE_URL/api/resources?search=Smoke%20resource%20$STAMP" "$TOKEN")
  expect_status "manual resource visible in library" 200 "$code"
  MANUAL_RESOURCE_ID=$(json_get 'd[0]["id"]' < /tmp/academy-smoke.json)
  code=$(request_status DELETE "$BASE_URL/api/admin/resources/$MANUAL_RESOURCE_ID" "$ADMIN_TOKEN")
  expect_status "admin deletes manual resource" 204 "$code"

  # Optional full URL ingestion -> review -> publish -> delete lifecycle
  if [ -n "$SMOKE_INGEST_URL" ]; then
    code=$(request_status POST "$BASE_URL/api/admin/resources/ingest" "$ADMIN_TOKEN" \
      "{\"url\":\"$SMOKE_INGEST_URL\"}")
    if [ "$code" != "200" ]; then
      echo "FAIL URL ingestion -> HTTP $code: $(head -c 400 /tmp/academy-smoke.json)"
      exit 1
    fi
    INGEST_STATUS=$(json_get 'd["status"]' < /tmp/academy-smoke.json)
    INGEST_JOB_ID=$(json_get 'd["jobId"]' < /tmp/academy-smoke.json)
    EXTRACT_STATUS=$(json_get 'd["generationStatus"]' < /tmp/academy-smoke.json)
    echo "OK   URL ingestion status=$INGEST_STATUS extraction=$EXTRACT_STATUS job=$INGEST_JOB_ID"
    if [ "$INGEST_STATUS" = "DUPLICATE" ]; then
      echo "NOTE $SMOKE_INGEST_URL was already imported; skipping review/publish checks"
    else
      code=$(request_status GET "$BASE_URL/api/admin/resources/jobs/$INGEST_JOB_ID" "$ADMIN_TOKEN")
      expect_status "admin reads ingestion job detail" 200 "$code"
      RESOURCE_ID=$(json_get 'd["resource"]["id"]' < /tmp/academy-smoke.json)
      RESOURCE_TITLE=$(json_get 'd["resource"]["title"]' < /tmp/academy-smoke.json)

      code=$(request_status PUT "$BASE_URL/api/admin/resources/$RESOURCE_ID" "$ADMIN_TOKEN" \
        "{\"summary\":\"Reviewed smoke summary $STAMP\"}")
      expect_status "admin edits imported resource" 200 "$code"

      code=$(request_status POST "$BASE_URL/api/admin/resources/jobs/$INGEST_JOB_ID/publish" "$ADMIN_TOKEN")
      expect_status "admin approves and publishes imported resource" 200 "$code"

      code=$(request_status GET "$BASE_URL/api/resources?search=Reviewed%20smoke%20summary%20$STAMP" "$TOKEN")
      expect_status "published imported resource visible in library" 200 "$code"

      code=$(request_status DELETE "$BASE_URL/api/admin/resources/jobs/$INGEST_JOB_ID" "$ADMIN_TOKEN")
      expect_status "admin deletes ingestion job" 204 "$code"
    fi
  else
    echo "SKIP full URL ingestion lifecycle (set SMOKE_INGEST_URL to a stable public HTML page)"
  fi

  code=$(request_status DELETE "$BASE_URL/api/admin/users/$NEW_USER_ID" "$ADMIN_TOKEN")
  expect_status "admin deletes managed user" 204 "$code"
  code=$(request_status POST "$BASE_URL/api/auth/login" "" \
    "{\"email\":\"$USERNAME\",\"password\":\"ResetPass456\"}")
  expect_status "deleted user login rejected" 401 "$code"
else
  echo "SKIP admin checks (set ADMIN_EMAIL and ADMIN_PASSWORD to enable)"
fi

echo "Smoke test passed."
