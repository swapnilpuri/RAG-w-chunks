#!/usr/bin/env bash
# compose-smoke-test.sh - disposable end-to-end check of the root compose database (M1.1-B).
#
# Usage: scripts/db/compose-smoke-test.sh     (repository root; needs Docker, java 21 and the built
#        command line: ./mvnw -pl database-migrations -am package -DskipTests)
#
# Runs the real compose.yaml under a unique compose project with a unique container name, volume name
# and free loopback port, random passwords and no .env: preflight, start, readiness, explicit
# migration, conformance, then the fail-closed preflight refusals (missing password, protected names,
# container, volume and port collisions). It removes only the container and volume it created, after
# checking their labels. Existing containers and volumes are never inspected, stopped or removed
# (the protected-name refusals are string comparisons).
set -euo pipefail
[ -f compose.yaml ] || { echo "smoke: run from the repository root" >&2; exit 2; }
export MSYS_NO_PATHCONV=1

RUN_ID="$(date +%s)$RANDOM"
export COMPOSE_PROJECT_NAME="ragsmoke$RUN_ID"
export RAG_DB_CONTAINER_NAME="ragsmoke-$RUN_ID-postgres"
export RAG_DB_VOLUME_NAME="ragsmoke_${RUN_ID}_pgdata"
secret() { LC_ALL=C tr -dc 'A-Za-z0-9' < /dev/urandom | head -c 32; }
export RAG_DB_ADMIN_PASSWORD="$(secret)" RAG_MIGRATOR_PASSWORD="$(secret)" RAG_INGEST_PASSWORD="$(secret)" RAG_READER_PASSWORD="$(secret)"
free_port() { local p; for p in $(seq 56000 56999 | shuf 2>/dev/null || seq 56000 56999); do
  (exec 3<>"/dev/tcp/127.0.0.1/$p") 2>/dev/null || { echo "$p"; return; }; done; return 1; }
export RAG_DB_PORT="$(free_port)"
failures=0
check() { if "$@"; then echo "smoke: PASS $CHECK"; else echo "smoke: FAIL $CHECK"; failures=$((failures + 1)); fi; }
# Refused with exit status 1 and the expected reason (not merely any failure).
expect_refused() { local pattern=$1 out status; shift; set +e; out=$("$@" 2>&1); status=$?; set -e
  [ "$status" -eq 1 ] && grep -q -- "$pattern" <<< "$out" || { echo "$out" | tail -n 3; return 1; }; }

cleanup() {
  local id
  id=$(docker ps -aq --filter "label=com.docker.compose.project=$COMPOSE_PROJECT_NAME" --filter "name=^/$RAG_DB_CONTAINER_NAME\$")
  [ -z "$id" ] || docker rm -f "$id" >/dev/null
  if [ "$(docker volume inspect --format '{{index .Labels "com.docker.compose.project"}}' "$RAG_DB_VOLUME_NAME" 2>/dev/null)" = "$COMPOSE_PROJECT_NAME" ]; then
    docker volume rm "$RAG_DB_VOLUME_NAME" >/dev/null
  fi
  docker network rm "${COMPOSE_PROJECT_NAME}_default" >/dev/null 2>&1 || true
  echo "smoke: removed this run's container, volume and network only"
}
trap cleanup EXIT

echo "smoke: project=$COMPOSE_PROJECT_NAME port=127.0.0.1:$RAG_DB_PORT"
CHECK="preflight on free names"; check bash scripts/db/preflight.sh
CHECK="start and become healthy (TCP plus bootstrap marker)"; check bash scripts/db/up.sh
CHECK="port bound to loopback only"; check test "$(docker port "$RAG_DB_CONTAINER_NAME" 5432/tcp)" = "127.0.0.1:$RAG_DB_PORT"
CHECK="no application tables before the explicit migration"
check test "$(docker exec "$RAG_DB_CONTAINER_NAME" psql -U rag_admin -d rag_studio -Atc "SELECT count(*) FROM pg_tables WHERE schemaname = 'public'")" = "0"
CHECK="explicit migration"; check bash scripts/db/rag-db.sh migrate
CHECK="full conformance"; check bash scripts/db/rag-db.sh conformance --mode full
CHECK="validate"; check bash scripts/db/rag-db.sh validate
CHECK="second migration executes nothing"; check bash -c "bash scripts/db/rag-db.sh migrate | grep -q '0 migration(s) executed'"
CHECK="preflight accepts its own running database"; check bash scripts/db/preflight.sh

CHECK="refuses a missing password"; check expect_refused "RAG_READER_PASSWORD must be set" env -u RAG_READER_PASSWORD bash scripts/db/preflight.sh
CHECK="refuses an empty password"; check expect_refused "RAG_INGEST_PASSWORD must be set" env RAG_INGEST_PASSWORD= bash scripts/db/preflight.sh
CHECK="refuses the protected legacy volume name"
check expect_refused "is protected" env RAG_DB_VOLUME_NAME=document-streaming-ingestion-service_postgres_data bash scripts/db/preflight.sh
CHECK="refuses the protected legacy container name"; check expect_refused "is protected" env RAG_DB_CONTAINER_NAME=pgvector-db bash scripts/db/preflight.sh
OTHER="ragsmokeother$RUN_ID"
CHECK="container name collision (another project)"
check expect_refused "container name collision" env COMPOSE_PROJECT_NAME="$OTHER" RAG_DB_VOLUME_NAME="${OTHER}_vol" RAG_DB_PORT=$((RAG_DB_PORT + 1)) bash scripts/db/preflight.sh
CHECK="volume collision (another project)"
check expect_refused "volume collision" env COMPOSE_PROJECT_NAME="$OTHER" RAG_DB_CONTAINER_NAME="$OTHER-c" RAG_DB_PORT=$((RAG_DB_PORT + 1)) bash scripts/db/preflight.sh
CHECK="port collision (another project)"
check expect_refused "port collision" env COMPOSE_PROJECT_NAME="$OTHER" RAG_DB_CONTAINER_NAME="$OTHER-c" RAG_DB_VOLUME_NAME="${OTHER}_vol" bash scripts/db/preflight.sh

echo "smoke: failures=$failures"
[ "$failures" -eq 0 ]
