#!/usr/bin/env bash
# run-db-integration-tests.sh - disposable database integration-test lane (M1.1-B, AC-M1.1-02/06).
#
# Usage: scripts/ci/run-db-integration-tests.sh [extra maven arguments]
#
# Topology (trusted orchestration on the host; nothing here needs repository secrets):
#   * one INTERNAL Docker network created for this run (`docker network create --internal`): no route
#     to the internet, no published ports, no host networking;
#   * two disposable fixture servers on it, pulled by immutable digest:
#       - pgvector/pgvector:1.0.0-pg17 (the approved database baseline),
#       - ankane/pgvector:v0.5.1 (historical PostgreSQL 15 / pgvector 0.5.1; legacy V0a fixtures only);
#   * one Maven runner container on the same network only, running the build OFFLINE (`-o`) with the
#     db-it profile. It gets no Docker socket, no host network and no provider credentials. It reaches
#     the fixtures by IP literal, so the JVM hostname-resolution guard of the test JVMs stays in force.
# Credentials are random per run. Every resource carries the label
# com.rag.advancedragstudio.disposable=<run id> and is removed by its recorded ID on exit. Existing
# containers, volumes and networks are never stopped, inspected for data, reused or pruned; a name
# collision fails the run instead.
#
# Environment (optional):
#   RAG_IT_RUNNER_IMAGE  runner image (default eclipse-temurin:21-jdk)
#   RAG_IT_MAVEN_CMD     Maven command inside the runner (default ./mvnw)
#   RAG_IT_M2            host Maven repository directory mounted as /m2 (default $HOME/.m2)
#   RAG_IT_LOG           log file (default db-it.log)
#   RAG_IT_RUNNER_USER   uid:gid of the runner (default the invoking user; Docker Desktop on Windows may
#                        need 0:0 when earlier container builds wrote target/ as root)
#   RAG_IT_ALLOW_EMPTY_MODULES=1
#                        LOCAL, FILTERED developer runs only (e.g. -pl demorag -am -Dit.test=X): accept
#                        upstream modules that ran no integration test. CI never sets it.
#
# Zero-test guard: Failsafe passes a module whose filter selected no test (it writes no summary), so
# after Maven every module that took part must have run at least one integration test and skipped
# none; stale reports are removed before the run so they cannot stand in for this run's results.
set -euo pipefail

PG_IMAGE="pgvector/pgvector:1.0.0-pg17@sha256:5b07d56d9dff59b4dcfa6bb385f1870c9c4a2f30389bab4444e8d361e0739061"
LEGACY_IMAGE="ankane/pgvector:v0.5.1@sha256:d3a9d8ac27bb7e05e333ef25b634d2625adaa85336ab729954b9e94859bf6fa7"
RUNNER_IMAGE="${RAG_IT_RUNNER_IMAGE:-eclipse-temurin:21-jdk}"
MAVEN_CMD="${RAG_IT_MAVEN_CMD:-./mvnw}"
M2_DIR="${RAG_IT_M2:-$HOME/.m2}"
# REV-B2A-02: `docker run -v NAME:/m2` with a bare relative NAME creates a named volume instead of
# bind-mounting a directory. Require an existing directory and pass its absolute host path.
[ -d "$M2_DIR" ] || { echo "db-it: Maven repository directory '$M2_DIR' (RAG_IT_M2) does not exist" >&2; exit 2; }
M2_DIR="$(cd "$M2_DIR" && (pwd -W 2>/dev/null || pwd))"
LOG="${RAG_IT_LOG:-db-it.log}"
# Host path of the repository for the bind mount (Git Bash on Windows needs the Windows form).
WORK_DIR="$(pwd -W 2>/dev/null || pwd)"

RUN_ID="$(date +%s)-$$-$RANDOM"
LABEL="com.rag.advancedragstudio.disposable=$RUN_ID"
NET="rag-it-net-$RUN_ID"
PG="rag-it-pg17-$RUN_ID"
LEGACY="rag-it-pg15-legacy-$RUN_ID"
RUNNER="rag-it-runner-$RUN_ID"
created_containers=()
created_network=""

# Git Bash on Windows rewrites /paths in arguments; the paths below are container paths.
export MSYS_NO_PATHCONV=1

cleanup() {
  local status=$?
  for id in "${created_containers[@]}"; do
    docker rm -f "$id" >/dev/null 2>&1 || true
  done
  if [ -n "$created_network" ]; then
    docker network rm "$created_network" >/dev/null 2>&1 || true
  fi
  echo "db-it: removed ${#created_containers[@]} disposable container(s) and the run network (run $RUN_ID)"
  exit "$status"
}
trap cleanup EXIT

random_secret() {
  head -c 48 /dev/urandom | od -An -tx1 | tr -d ' \n' | cut -c1-40
}

for name in "$PG" "$LEGACY" "$RUNNER"; do
  if docker container inspect "$name" >/dev/null 2>&1; then
    echo "db-it: container name $name already exists; refusing to touch it" >&2
    exit 1
  fi
done
if docker network inspect "$NET" >/dev/null 2>&1; then
  echo "db-it: network $NET already exists; refusing to touch it" >&2
  exit 1
fi

created_network=$(docker network create --internal --label "$LABEL" "$NET")
echo "db-it: internal network $NET created (run $RUN_ID)"

ADMIN_PW=$(random_secret)
LEGACY_PW=$(random_secret)

start_db() {  # name image password extra-args...
  local name=$1 image=$2 password=$3
  shift 3
  local id
  id=$(docker run -d --name "$name" --label "$LABEL" --network "$NET" \
    -e POSTGRES_USER=rag_it_admin -e POSTGRES_DB=rag_it_admin -e POSTGRES_PASSWORD="$password" \
    --tmpfs /var/lib/postgresql/data:rw,size=6g \
    "$image" "$@")
  created_containers+=("$id")
}

start_db "$PG" "$PG_IMAGE" "$ADMIN_PW" \
  -c shared_buffers=256MB -c maintenance_work_mem=1GB -c max_connections=200 -c max_wal_size=4GB
start_db "$LEGACY" "$LEGACY_IMAGE" "$LEGACY_PW"

wait_ready() {
  local name=$1
  for _ in $(seq 1 90); do
    # TCP readiness: the image's temporary init server listens on the Unix socket only.
    if docker exec "$name" pg_isready -h 127.0.0.1 -U rag_it_admin -d rag_it_admin -q 2>/dev/null; then
      return 0
    fi
    sleep 1
  done
  echo "db-it: $name did not become ready" >&2
  docker logs "$name" 2>&1 | tail -20 >&2
  return 1
}
wait_ready "$PG"
wait_ready "$LEGACY"

ip_of() {
  docker inspect -f "{{(index .NetworkSettings.Networks \"$NET\").IPAddress}}" "$1"
}
PG_IP=$(ip_of "$PG")
LEGACY_IP=$(ip_of "$LEGACY")
echo "db-it: fixtures ready: pg17=$PG_IP ($(docker exec "$PG" psql -U rag_it_admin -d rag_it_admin -Atc 'SHOW server_version')), legacy=$LEGACY_IP ($(docker exec "$LEGACY" psql -U rag_it_admin -d rag_it_admin -Atc 'SHOW server_version'))"
docker image inspect --format 'db-it: runner image {{index .RepoDigests 0}}' "$RUNNER_IMAGE" 2>/dev/null || true

set +e
docker run --rm --name "$RUNNER" --label "$LABEL" --network "$NET" \
  --user "${RAG_IT_RUNNER_USER:-$(id -u):$(id -g)}" \
  -e HOME=/tmp -e MAVEN_USER_HOME=/m2 -e MAVEN_ARGS="-Dmaven.repo.local=/m2/repository" \
  -e RAG_IT_DB_HOST="$PG_IP" -e RAG_IT_DB_PORT=5432 \
  -e RAG_IT_ADMIN_USER=rag_it_admin -e RAG_IT_ADMIN_PASSWORD="$ADMIN_PW" \
  -e RAG_IT_LEGACY_DB_HOST="$LEGACY_IP" -e RAG_IT_LEGACY_DB_PORT=5432 \
  -e RAG_IT_LEGACY_ADMIN_USER=rag_it_admin -e RAG_IT_LEGACY_ADMIN_PASSWORD="$LEGACY_PW" \
  -v "$M2_DIR:/m2" -v "$WORK_DIR:/work" -w /work \
  "$RUNNER_IMAGE" \
  bash -c "java -version 2>&1 | head -1 && rm -rf ./*/target/failsafe-reports && $MAVEN_CMD -B -o -ntp -Pdb-it verify -Drag.it.skip-unit-tests=true $*" \
  2>&1 | tee "$LOG"
status=${PIPESTATUS[0]}
set -e
echo "db-it: Maven exit status $status"
# Sum one attribute over the <testsuite> elements of a module's Failsafe reports (0 when none).
suite_total() {
  cat "$1"/TEST-*.xml 2>/dev/null | grep -o '<testsuite [^>]*' | grep -o " $2=\"[0-9]*\"" \
    | grep -o '[0-9][0-9]*' | awk '{ s += $1 } END { print s + 0 }' || true
}
if [ "$status" -eq 0 ]; then
  for reports in ./*/target/failsafe-reports; do
    [ -d "$reports" ] || continue
    module="${reports#./}"; module="${module%%/*}"
    ran=$(suite_total "$reports" tests)
    skipped=$(suite_total "$reports" skipped)
    if [ "$skipped" -ne 0 ]; then
      echo "db-it: FAIL: $module skipped $skipped integration test(s); skips are failures" | tee -a "$LOG"
      status=1
    elif [ "$ran" -eq 0 ]; then
      if [ "${RAG_IT_ALLOW_EMPTY_MODULES:-0}" = "1" ]; then
        echo "db-it: WARNING: $module ran no integration test (accepted: RAG_IT_ALLOW_EMPTY_MODULES=1, local filtered run)" | tee -a "$LOG"
      else
        echo "db-it: FAIL: $module ran no integration test; a zero-test suite is a failure" | tee -a "$LOG"
        status=1
      fi
    else
      echo "db-it: $module ran $ran integration test(s), 0 skipped" | tee -a "$LOG"
    fi
  done
fi
exit "$status"
