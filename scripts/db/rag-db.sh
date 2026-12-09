#!/usr/bin/env bash
# rag-db.sh - run the database command line against the root development database (M1.1-B).
#
# Usage: scripts/db/rag-db.sh <command> [options]      (from the repository root)
#   scripts/db/rag-db.sh info
#   scripts/db/rag-db.sh validate
#   scripts/db/rag-db.sh migrate          (adds --expected-database rag_studio)
#   scripts/db/rag-db.sh conformance --mode full
# Build the command line once with: ./mvnw -pl database-migrations -am package -DskipTests
#
# Connection: RAG_DB_URL (default jdbc:postgresql://127.0.0.1:${RAG_DB_PORT:-55432}/rag_studio),
# RAG_DB_USER (default rag_migrator), and the password from RAG_DB_PASSWORD or, failing that,
# RAG_MIGRATOR_PASSWORD from the environment or the root .env (read literally, never executed).
set -euo pipefail
[ -f compose.yaml ] || { echo "rag-db: run from the repository root" >&2; exit 2; }
[ $# -ge 1 ] || { sed -n '3,9p' "$0"; exit 2; }

env_value() {
  # Literal KEY=VALUE lookup in .env; no shell evaluation of the file.
  [ -f .env ] || return 0
  grep -E "^$1=" .env | tail -n 1 | cut -d= -f2- | sed -e 's/^"\(.*\)"$/\1/' -e "s/^'\(.*\)'\$/\1/" | tr -d '\r'
}

JAR=$(ls database-migrations/target/database-migrations-*-cli.jar 2>/dev/null | head -n 1 || true)
[ -n "$JAR" ] || { echo "rag-db: build the command line first: ./mvnw -pl database-migrations -am package -DskipTests" >&2; exit 2; }

PORT="${RAG_DB_PORT:-$(env_value RAG_DB_PORT)}"
export RAG_DB_URL="${RAG_DB_URL:-jdbc:postgresql://127.0.0.1:${PORT:-55432}/rag_studio}"
export RAG_DB_USER="${RAG_DB_USER:-rag_migrator}"
if [ -z "${RAG_DB_PASSWORD:-}" ]; then
  RAG_DB_PASSWORD="${RAG_MIGRATOR_PASSWORD:-$(env_value RAG_MIGRATOR_PASSWORD)}"
  export RAG_DB_PASSWORD
fi
[ -n "$RAG_DB_PASSWORD" ] || { echo "rag-db: set RAG_MIGRATOR_PASSWORD (environment or .env) or RAG_DB_PASSWORD" >&2; exit 2; }

command=$1; shift
case "$command" in
  migrate|adopt|recover-v2)
    case " $* " in *" --expected-database "*) ;; *) set -- --expected-database rag_studio "$@" ;; esac ;;
esac
exec java -jar "$JAR" "$command" "$@"
