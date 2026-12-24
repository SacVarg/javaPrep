#!/usr/bin/env bash
# End-to-end smoke test against a running backend.
# Usage: BASE_URL=http://localhost:8080 scripts/smoke-test.sh
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
EMAIL="smoke-$(date +%s)@example.com"
PASSWORD="Password123!"

echo "Health: $(curl -sf "$BASE_URL/api/health")"

REGISTER=$(curl -sf -X POST "$BASE_URL/api/auth/register" \
  -H 'Content-Type: application/json' \
  -d "{\"email\":\"$EMAIL\",\"password\":\"$PASSWORD\",\"displayName\":\"Smoke Tester\"}")
TOKEN=$(printf '%s' "$REGISTER" | python3 -c 'import sys,json; print(json.load(sys.stdin)["token"])')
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

QUESTION_ID=$(curl -sf -H "$AUTH" "$BASE_URL/api/questions?size=1" | python3 -c 'import sys,json; print(json.load(sys.stdin)["content"][0]["id"])')
curl -sf -X POST "$BASE_URL/api/questions/$QUESTION_ID/attempt" -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"rating":4,"confidence":4,"answerText":"Smoke answer","timeSpentSeconds":30}' >/dev/null
echo "OK   attempt recording"

echo "Smoke test passed."
