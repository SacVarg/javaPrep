#!/usr/bin/env bash
# Runs the full local verification suite. Requires Java 21, Maven, Node 20+ and a PostgreSQL database.
set -euo pipefail
cd "$(dirname "$0")/.."

echo "== Backend tests =="
(cd backend && mvn -B verify)

echo "== Frontend tests =="
(cd frontend && npm test -- --run)

echo "== Frontend production build =="
(cd frontend && npm run build)

echo "All local checks passed."
