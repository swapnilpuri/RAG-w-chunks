#!/usr/bin/env bash
# up.sh - start the root development database after the fail-closed preflight (M1.1-B).
#
# Usage: scripts/db/up.sh   (from the repository root)
# Waits until the container is healthy (TCP readiness plus the bootstrap identity marker) and fails
# when it does not become healthy in time. It never migrates: run scripts/db/rag-db.sh migrate next.
set -euo pipefail
[ -f compose.yaml ] || { echo "up: run from the repository root" >&2; exit 2; }
bash scripts/db/preflight.sh
docker compose -f compose.yaml up -d --wait --wait-timeout "${RAG_DB_WAIT_SECONDS:-180}" rag-postgres
echo "up: database ready. Next: scripts/db/rag-db.sh migrate"
