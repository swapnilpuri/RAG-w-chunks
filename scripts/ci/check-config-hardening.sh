#!/usr/bin/env sh
# check-config-hardening.sh - static configuration checks for SEC-006a (M1.1-A, extended in M1.1-B).
#
# Usage: scripts/ci/check-config-hardening.sh [REPO_DIR]
#
# 1. Tracked active configuration (application*.properties/yml under src/main, compose files,
#    .env.example) contains no usable default database password: no former default value, no
#    `${..._PASSWORD:default}` / `${..._PASSWORD-default}` fallback, no literal compose password, every
#    compose image pinned by digest (never `latest`), and empty password placeholders in .env.example.
# 2. With Docker Compose available (required when REQUIRE_COMPOSE=1, as in CI), the root compose
#    file is validated statically with `docker compose config` (no container, volume or network is
#    created, and no Docker daemon resource is touched):
#      - each required password, missing or empty, is rejected;
#      - with throwaway values, every published port is bound to 127.0.0.1;
#      - the volume is a new, project-specific one and never the retired ingestion stack's volume.
#    An empty --env-file is passed, so a developer's real .env is never read. Resolved configuration is
#    never printed.
# Exit status: 0 = pass, 1 = violation, 2 = environment error.
set -eu

cd "${1:-.}"
COMPOSE_FILE="compose.yaml"
COMPOSE_PASSWORDS="RAG_DB_ADMIN_PASSWORD RAG_MIGRATOR_PASSWORD RAG_INGEST_PASSWORD RAG_READER_PASSWORD"
PROTECTED_VOLUME="document-streaming-ingestion-service_postgres_data"
FORMER_DEFAULT="rag_""password"
violations=0

fail() {
  echo "FAIL: $*"
  violations=$((violations + 1))
}

PY=""
for candidate in python3 python; do
  if command -v "$candidate" >/dev/null 2>&1 && "$candidate" -c 'import json' >/dev/null 2>&1; then
    PY=$candidate
    break
  fi
done

# --- 1. static scan of active configuration -------------------------------------------------------
config_list=$(mktemp)
git ls-files | grep -E '(^|/)src/main/resources/application[^/]*\.(properties|ya?ml)$|(^|/)(docker-)?compose[^/]*\.ya?ml$|(^|/)\.env\.example$' > "$config_list" || true
checked=0
while IFS= read -r f; do
  [ -f "$f" ] || continue
  checked=$((checked + 1))
  if grep -q "$FORMER_DEFAULT" "$f"; then
    fail "former default database password present in $f"
  fi
  if grep -Eq '\$\{[A-Z_]*PASSWORD(-|:[^?])' "$f"; then
    fail "a password variable has a fallback default in $f"
  fi
  case "$f" in
    *.properties)
      if grep -Eq '^[[:space:]]*spring\.datasource\.password[[:space:]]*=' "$f" \
         && ! grep -Eq '^[[:space:]]*spring\.datasource\.password[[:space:]]*=[[:space:]]*\$\{DB_PASSWORD\}[[:space:]]*$' "$f"; then
        fail "spring.datasource.password must be exactly \${DB_PASSWORD} in $f"
      fi ;;
    *compose*.yml|*compose*.yaml)
      if grep -Eq '^[[:space:]]*[A-Z_]*PASSWORD:' "$f" \
         && grep -E '^[[:space:]]*[A-Z_]*PASSWORD:' "$f" | grep -Evq ':[[:space:]]*\$\{[A-Z_]+:\?'; then
        fail "every compose password must be a required variable (\${VAR:?...}) in $f"
      fi
      if grep -Eq '^[[:space:]]*image:' "$f" \
         && grep -E '^[[:space:]]*image:' "$f" | grep -Evq '@sha256:[0-9a-f]{64}[[:space:]]*$'; then
        fail "every compose image must be pinned by digest in $f"
      fi
      if grep -Eq '^[[:space:]]*image:.*:latest' "$f"; then
        fail "compose image uses a latest tag in $f"
      fi ;;
    *.env.example)
      if grep -Eq '^[[:space:]]*[A-Z_]*PASSWORD=[^[:space:]#]' "$f"; then
        fail "password placeholders must be empty in $f"
      fi ;;
  esac
done < "$config_list"
rm -f "$config_list"
echo "static scan: $checked active configuration files checked"
[ "$checked" -gt 0 ] || fail "no active configuration files found (wrong directory?)"

# --- 2. docker compose static validation ----------------------------------------------------------
if docker compose version >/dev/null 2>&1; then
  [ -n "$PY" ] || { echo "check-config-hardening: python is required for the compose check" >&2; exit 2; }
  empty_env=$(mktemp)
  : > "$empty_env"
  project="rag-m11b-static-config-check"
  # Reads the resolved configuration (JSON) on stdin; argv[1] is the protected volume name.
  PORT_CHECK='import json, sys
cfg = json.load(sys.stdin)
bad, seen = [], 0
for name, svc in (cfg.get("services") or {}).items():
    for port in svc.get("ports") or []:
        seen += 1
        if port.get("host_ip") != "127.0.0.1":
            bad.append(name + ": published=" + str(port.get("published")) + " host_ip=" + repr(port.get("host_ip")))
if seen == 0:
    print("compose: no published ports found"); sys.exit(1)
for b in bad:
    print("compose: non-loopback port binding " + b)
vols = [v.get("name") for v in (cfg.get("volumes") or {}).values()]
if sys.argv[1] in vols or any(v.get("external") for v in (cfg.get("volumes") or {}).values()):
    print("compose: forbidden volume (protected or external)"); sys.exit(1)
print(f"compose: {seen} published port(s), all bound to 127.0.0.1; volumes {vols}" if not bad else "")
sys.exit(1 if bad else 0)'

  throwaway_env() {
    for v in $COMPOSE_PASSWORDS; do printf '%s=static-check-throwaway-%s\n' "$v" "$v"; done
  }
  for v in $COMPOSE_PASSWORDS; do
    if env $(throwaway_env) env -u "$v" docker compose --env-file "$empty_env" -p "$project" -f "$COMPOSE_FILE" config >/dev/null 2>&1; then
      fail "compose accepted a missing $v"
    else
      echo "compose: missing $v rejected"
    fi
    if env $(throwaway_env) "$v=" docker compose --env-file "$empty_env" -p "$project" -f "$COMPOSE_FILE" config >/dev/null 2>&1; then
      fail "compose accepted an empty $v"
    else
      echo "compose: empty $v rejected"
    fi
  done

  resolved=$(mktemp)
  if env $(throwaway_env) docker compose --env-file "$empty_env" -p "$project" -f "$COMPOSE_FILE" config --format json > "$resolved" 2>/dev/null; then
    if "$PY" -c "$PORT_CHECK" "$PROTECTED_VOLUME" < "$resolved"; then :; else fail "compose publishes a port beyond 127.0.0.1 or uses a forbidden volume"; fi
  else
    fail "compose config failed with throwaway passwords"
  fi
  rm -f "$resolved" "$empty_env"
elif [ "${REQUIRE_COMPOSE:-0}" = "1" ]; then
  echo "check-config-hardening: docker compose is required (REQUIRE_COMPOSE=1) but not available" >&2
  exit 2
else
  echo "compose: docker compose not available, compose checks skipped (set REQUIRE_COMPOSE=1 to require them)"
fi

echo "check-config-hardening: violations=$violations"
[ "$violations" -eq 0 ]
