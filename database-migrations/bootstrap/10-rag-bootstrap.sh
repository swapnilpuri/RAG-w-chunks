#!/usr/bin/env bash
# First-initialisation hook for the root compose database (M1.1-B, HD-04).
#
# The PostgreSQL image runs this only when it initialises an EMPTY data directory (a new volume), as
# the bootstrap superuser, before the server accepts TCP connections. It applies the database bootstrap
# (roles, extension, ownership, PUBLIC privilege removal, identity marker) and sets the login passwords
# of the migrator and the two runtime roles from required environment variables.
# It never creates application tables: those belong to the explicit migration step.
set -euo pipefail

for var in RAG_MIGRATOR_PASSWORD RAG_INGEST_PASSWORD RAG_READER_PASSWORD; do
  if [ -z "${!var:-}" ]; then
    echo "rag bootstrap: $var must be set to a non-empty value" >&2
    exit 1
  fi
done

psql -v ON_ERROR_STOP=1 --no-psqlrc --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -f /rag-bootstrap/bootstrap.sql

psql -v ON_ERROR_STOP=1 --no-psqlrc --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -v migrator_pw="$RAG_MIGRATOR_PASSWORD" \
  -v ingest_pw="$RAG_INGEST_PASSWORD" \
  -v reader_pw="$RAG_READER_PASSWORD" <<'SQL'
ALTER ROLE rag_migrator PASSWORD :'migrator_pw';
ALTER ROLE rag_ingest PASSWORD :'ingest_pw';
ALTER ROLE rag_reader PASSWORD :'reader_pw';
SQL

echo "rag bootstrap: roles, extension and privileges prepared for database $POSTGRES_DB (no application tables created)"
