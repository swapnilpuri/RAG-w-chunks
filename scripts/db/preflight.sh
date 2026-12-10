#!/usr/bin/env bash
# preflight.sh - fail-closed collision checks for the root development database (M1.1-B, ARCH-001).
#
# Usage: scripts/db/preflight.sh            (from the repository root; reads compose.yaml and .env)
#
# Resolves the container name, volume name and published port from `docker compose config`, then
# refuses to continue when any of them is already taken by something that is not this project's own
# development database:
#   * a container with the same name that is not labelled as this project's database;
#   * a volume with the same name that is not labelled as this project's database volume;
#   * the host port already published by another container or accepting connections.
# Known protected names (the retired ingestion stack's container and volume) are refused outright and
# never inspected. The script only reads: it never starts, stops, removes or prunes anything.
# Exit status: 0 = safe to start, 1 = collision or refused name, 2 = environment error.
set -euo pipefail

PROTECTED_VOLUMES="document-streaming-ingestion-service_postgres_data"
PROTECTED_CONTAINERS="pgvector-db"
NAME_PATTERN='^[a-z0-9][a-z0-9_.-]{2,62}$'

die() { echo "preflight: $*" >&2; exit "${2:-1}"; }

docker compose version >/dev/null 2>&1 || die "docker compose is required" 2
PY=""
for candidate in python3 python; do
  if command -v "$candidate" >/dev/null 2>&1 && "$candidate" -c 'import json' >/dev/null 2>&1; then PY=$candidate; break; fi
done
[ -n "$PY" ] || die "python 3 is required to read the resolved compose configuration" 2
[ -f compose.yaml ] || die "run from the repository root (compose.yaml not found)" 2

resolved=$(mktemp)
trap 'rm -f "$resolved"' EXIT
# Fails here (without printing values) when a required password is missing or empty.
if ! docker compose -f compose.yaml config --format json > "$resolved" 2>/dev/null; then
  docker compose -f compose.yaml config >/dev/null 2>"$resolved.err" || true
  grep -o '[A-Z_]* must be set[^"]*' "$resolved.err" >&2 || true
  rm -f "$resolved.err"
  die "compose configuration is incomplete (see .env.example); nothing was started" 1
fi
# The resolved configuration is passed on stdin (portable across Linux and Git Bash on Windows).
RESOLVE='import json, sys
cfg = json.load(sys.stdin)
svc = cfg["services"]["rag-postgres"]
ports = svc.get("ports") or []
if len(ports) != 1 or ports[0].get("host_ip") != "127.0.0.1":
    sys.exit("expected exactly one loopback port binding")
print(cfg["name"], svc["container_name"], cfg["volumes"]["rag_studio_data"]["name"], ports[0]["published"])'
resolved_values=$("$PY" -c "$RESOLVE" < "$resolved") || die "could not read the resolved compose configuration" 2
read -r PROJECT CONTAINER VOLUME PORT <<< "$resolved_values"

for name in "$PROJECT" "$CONTAINER" "$VOLUME"; do
  [[ "$name" =~ $NAME_PATTERN ]] || die "refused name '$name' (allowed: $NAME_PATTERN)"
done
[[ "$PORT" =~ ^[0-9]+$ ]] && [ "$PORT" -ge 1024 ] && [ "$PORT" -le 65535 ] || die "refused port '$PORT'"
for p in $PROTECTED_VOLUMES; do [ "$VOLUME" != "$p" ] || die "volume '$VOLUME' is protected and is never used by this project"; done
for p in $PROTECTED_CONTAINERS; do [ "$CONTAINER" != "$p" ] || die "container name '$CONTAINER' is protected"; done

own_container=false
if labels=$(docker container inspect --format '{{index .Config.Labels "com.docker.compose.project"}}|{{index .Config.Labels "com.rag.advancedragstudio.resource"}}' "$CONTAINER" 2>/dev/null); then
  [ "$labels" = "$PROJECT|dev-database" ] || die "container name collision: '$CONTAINER' exists and is not this project's database. Choose RAG_DB_CONTAINER_NAME; the existing container is left untouched."
  own_container=true
  echo "preflight: container '$CONTAINER' exists and belongs to this project"
else
  echo "preflight: container name '$CONTAINER' is free"
fi

if labels=$(docker volume inspect --format '{{index .Labels "com.docker.compose.project"}}|{{index .Labels "com.rag.advancedragstudio.resource"}}' "$VOLUME" 2>/dev/null); then
  [ "$labels" = "$PROJECT|dev-database-volume" ] || die "volume collision: '$VOLUME' exists and is not this project's database volume. Choose RAG_DB_VOLUME_NAME; the existing volume is left untouched."
  echo "preflight: volume '$VOLUME' exists and belongs to this project (existing data is kept; bootstrap does not re-run)"
else
  echo "preflight: volume name '$VOLUME' is free (a new volume will be created and bootstrapped)"
fi

publishers=$(docker ps --filter "publish=$PORT" --format '{{.Names}}')
if [ -n "$publishers" ] && [ "$publishers" != "$CONTAINER" ]; then
  die "port collision: 127.0.0.1:$PORT is published by another container. Choose RAG_DB_PORT; nothing was stopped."
fi
if [ -z "$publishers" ] && (exec 3<>"/dev/tcp/127.0.0.1/$PORT") 2>/dev/null; then
  die "port collision: something already listens on 127.0.0.1:$PORT. Choose RAG_DB_PORT; nothing was stopped."
fi
if [ "$own_container" = true ] && [ -n "$publishers" ]; then
  echo "preflight: port 127.0.0.1:$PORT is published by this project's container"
else
  echo "preflight: port 127.0.0.1:$PORT is free"
fi
echo "preflight: OK (container=$CONTAINER volume=$VOLUME port=127.0.0.1:$PORT)"
