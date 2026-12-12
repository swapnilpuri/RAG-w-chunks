#!/usr/bin/env bash
# readme-smoke.sh - executes the README's marked commands end to end (M1.4, AC-M1.4-07; also AC-M1.4-08).
#
# Usage: scripts/ci/readme-smoke.sh          (repository root; needs Docker, JDK 21 on PATH, curl, python3)
#        scripts/ci/readme-smoke.sh --list   (only print the marked blocks that would run)
#
# Every ```bash block in Readme.md that is preceded by a marker comment is executed, in order:
#   <!-- readme-smoke: run -->         must exit 0
#   <!-- readme-smoke: background -->  started in the background (the service); stopped at the end
#   <!-- readme-smoke: check -->       run after the service is ready; must exit 0
# The commands run as written, with a disposable environment instead of a developer's .env: a unique
# compose project, container, volume and free loopback database port, random passwords and API key, and a
# placeholder GOOGLE_API_KEY (cloud provider calls stay disabled, as packaged). The harness then asserts
# the documented behaviour: readiness UP, 401 without a key, 503 PROVIDER_DISABLED with a key, metrics
# behind the key, no question text in the service log, and readiness DOWN within 15 s after the database
# stops. Only this run's container, volume and network are removed; nothing else is inspected or touched.
set -euo pipefail
[ -f compose.yaml ] && [ -f Readme.md ] || { echo "readme-smoke: run from the repository root" >&2; exit 2; }
export MSYS_NO_PATHCONV=1
LIST_ONLY=""; [ "${1:-}" != "--list" ] || LIST_ONLY=yes
[ -n "$LIST_ONLY" ] || [ ! -f .env ] || { echo "readme-smoke: refusing to run with a .env in the repository root" >&2; exit 2; }

RUN_ID="$(date +%s)$RANDOM"
export COMPOSE_PROJECT_NAME="ragreadme$RUN_ID"
export RAG_DB_CONTAINER_NAME="ragreadme-$RUN_ID-postgres"
export RAG_DB_VOLUME_NAME="ragreadme_${RUN_ID}_pgdata"
secret() { LC_ALL=C tr -dc 'A-Za-z0-9' < /dev/urandom | head -c 32 || true; }
export RAG_DB_ADMIN_PASSWORD="$(secret)" RAG_MIGRATOR_PASSWORD="$(secret)" RAG_INGEST_PASSWORD="$(secret)" RAG_READER_PASSWORD="$(secret)"
export RAG_SECURITY_API_KEYS="readme-smoke-$(secret)"
export GOOGLE_API_KEY="readme-smoke-placeholder-not-a-key"
unset SPRING_PROFILES_ACTIVE RAG_PROVIDER_CLOUD_ENABLED || true
port_busy() { (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null; }
free_port() { local p; for p in $(seq 57000 57999 | shuf 2>/dev/null || seq 57000 57999); do
  port_busy "$p" || { echo "$p"; return; }; done; return 1; }
export RAG_DB_PORT="$(free_port)"
export RAG_DB_URL="jdbc:postgresql://127.0.0.1:$RAG_DB_PORT/rag_studio"
API=http://127.0.0.1:8081
[ -n "$LIST_ONLY" ] || ! port_busy 8081 || { echo "readme-smoke: port 8081 is in use; stop the local RAG API first" >&2; exit 2; }

WORK="$(mktemp -d)"
PYWORK="$WORK"; ! command -v cygpath >/dev/null || PYWORK="$(cygpath -m "$WORK")"   # Git Bash
SERVICE_PID=""
cleanup() {
  [ -z "$SERVICE_PID" ] || kill "$SERVICE_PID" 2>/dev/null || true
  [ -z "$SERVICE_PID" ] || wait "$SERVICE_PID" 2>/dev/null || true
  local id
  id=$(docker ps -aq --filter "label=com.docker.compose.project=$COMPOSE_PROJECT_NAME" --filter "name=^/$RAG_DB_CONTAINER_NAME\$")
  [ -z "$id" ] || docker rm -f "$id" >/dev/null
  if [ "$(docker volume inspect --format '{{index .Labels "com.docker.compose.project"}}' "$RAG_DB_VOLUME_NAME" 2>/dev/null)" = "$COMPOSE_PROJECT_NAME" ]; then
    docker volume rm "$RAG_DB_VOLUME_NAME" >/dev/null
  fi
  docker network rm "${COMPOSE_PROJECT_NAME}_default" >/dev/null 2>&1 || true
  rm -rf "$WORK"
  echo "readme-smoke: removed this run's service, container, volume and network only"
}
trap cleanup EXIT

# Extract the marked blocks (kind<TAB>index) into $WORK/<index>.<kind>.sh.
python3 - Readme.md "$PYWORK" <<'PY'
import re, sys, pathlib
text = pathlib.Path(sys.argv[1]).read_text(encoding='utf-8')
blocks = re.findall(r'<!-- readme-smoke: (run|background|check) -->\s*\n```bash\n(.*?)```', text, re.S)
if not blocks or not any(k == 'background' for k, _ in blocks) or not any(k == 'check' for k, _ in blocks):
    sys.exit('readme-smoke: Readme.md has no complete set of marked blocks (run, background, check)')
for i, (kind, body) in enumerate(blocks):
    pathlib.Path(sys.argv[2], f'{i:02d}.{kind}.sh').write_text(body, encoding='utf-8')
    print(f'readme-smoke: block {i:02d} ({kind}): ' + '; '.join(l.split('#')[0].strip() for l in body.splitlines() if l.strip() and not l.lstrip().startswith('#')))
PY
if [ -n "$LIST_ONLY" ]; then exit 0; fi

failures=0
pass() { echo "readme-smoke: PASS $*"; }
fail() { echo "readme-smoke: FAIL $*"; failures=$((failures + 1)); }
wait_ready() {
  local i
  for i in $(seq 1 120); do
    [ -n "$SERVICE_PID" ] && ! kill -0 "$SERVICE_PID" 2>/dev/null && { tail -n 40 "$WORK/service.log"; return 1; }
    curl -fsS "$API/actuator/health/readiness" 2>/dev/null | grep -q '"status":"UP"' && return 0
    sleep 1
  done
  tail -n 40 "$WORK/service.log"; return 1
}

echo "readme-smoke: project=$COMPOSE_PROJECT_NAME database=127.0.0.1:$RAG_DB_PORT"
for block in "$WORK"/*.sh; do
  case "$block" in
    *.run.sh) bash -euo pipefail "$block" || { echo "readme-smoke: FAIL README block $(basename "$block")"; exit 1; } ;;
    *.background.sh)
      bash -euo pipefail "$block" > "$WORK/service.log" 2>&1 &
      SERVICE_PID=$!
      if wait_ready; then pass "service from the README became ready (readiness UP with the database)"; else fail "service did not become ready"; exit 1; fi ;;
    *.check.sh)
      if out=$(bash -euo pipefail "$block" 2>&1); then pass "README check commands ran"; echo "$out" | sed 's/^/readme-smoke:   /'; else echo "$out"; fail "README check commands"; fi ;;
  esac
done

status() { curl -s -o "$WORK/body" -D "$WORK/headers" -w '%{http_code}' "$@"; }
[ "$(status "$API/actuator/health/liveness")" = 200 ] && pass "liveness 200" || fail "liveness"
code=$(status "$API/api/rag/v1/ask?query=readme-smoke-question-marker")
[ "$code" = 401 ] && grep -qi '^WWW-Authenticate: ApiKey' "$WORK/headers" && grep -q '"errorCode":"UNAUTHORIZED"' "$WORK/body" \
  && pass "no key: 401 UNAUTHORIZED with WWW-Authenticate" || fail "no key: expected 401, got $code"
code=$(status -H "X-API-Key: wrong-key-but-long-enough-000000" "$API/api/rag/v1/ask?query=readme-smoke-question-marker")
[ "$code" = 401 ] && pass "wrong key: 401" || fail "wrong key: expected 401, got $code"
code=$(status -H "X-API-Key: $RAG_SECURITY_API_KEYS" "$API/api/rag/v1/ask?query=readme-smoke-question-marker")
[ "$code" = 503 ] && grep -q '"errorCode":"PROVIDER_DISABLED"' "$WORK/body" \
  && pass "valid key: 503 PROVIDER_DISABLED (cloud calls off by default)" || fail "valid key: expected 503 PROVIDER_DISABLED, got $code $(cat "$WORK/body")"
[ "$(status "$API/actuator/prometheus")" = 401 ] && pass "metrics need the key" || fail "metrics without key"
# REV-G1-01 on the packaged jar: alternative path forms that Tomcat and Spring MVC route to protected endpoints
# (sent as is, without client-side normalization) still need the key.
for alt in "/%61ctuator/prometheus" "/actuator;x=1/prometheus" "/%61pi/rag/v1/ask?query=readme-smoke-question-marker" \
           "/api;x=1/rag/v1/ask?query=readme-smoke-question-marker"; do
  code=$(status --path-as-is "$API$alt")
  [ "$code" = 401 ] && pass "no key, alternative path $alt: 401" || fail "no key, alternative path $alt: expected 401, got $code"
done
[ "$(status -H "X-API-Key: $RAG_SECURITY_API_KEYS" "$API/actuator/prometheus")" = 200 ] \
  && grep -q '^http_server_requests_seconds_count{.*status="401"' "$WORK/body" \
  && grep -q '^http_server_requests_seconds_bucket' "$WORK/body" \
  && pass "metrics with the key: request counts by status and latency buckets" || fail "metrics with the key"
grep -q "AUDIT cloud-provider-usage" "$WORK/service.log" && fail "cloud usage audit entry present although disabled" \
  || pass "no cloud-usage audit entry (disabled)"
grep -q "readme-smoke-question-marker" "$WORK/service.log" && fail "the question text appears in the service log" \
  || pass "the question text is not in the service log"

docker stop "$RAG_DB_CONTAINER_NAME" >/dev/null
start=$(date +%s); down=""
while [ $(( $(date +%s) - start )) -le 15 ]; do
  code=$(status "$API/actuator/health/readiness")
  if [ "$code" = 503 ] && grep -q '"status":"DOWN"' "$WORK/body"; then down=yes; break; fi
  sleep 1
done
[ -n "$down" ] && pass "readiness DOWN (503) within $(( $(date +%s) - start )) s of the database stopping" || fail "readiness did not go DOWN within 15 s"
[ "$(status "$API/actuator/health/liveness")" = 200 ] && pass "liveness stays UP during the database outage" || fail "liveness during outage"

echo "readme-smoke: failures=$failures"
[ "$failures" -eq 0 ]
