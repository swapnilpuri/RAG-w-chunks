#!/usr/bin/env sh
# check-config-hardening.sh - static configuration checks for SEC-006a (M1.1-A).
#
# Usage: scripts/ci/check-config-hardening.sh [REPO_DIR]
#
# 1. Tracked active configuration (application*.properties/yml under src/main, compose files,
#    .env.example) contains no usable default database password: no former default value, no
#    `${DB_PASSWORD:default}` / `${DB_PASSWORD-default}` fallback, no literal POSTGRES_PASSWORD.
# 2. With Docker Compose available (required when REQUIRE_COMPOSE=1, as in CI), the ingestion compose
#    file is validated statically with `docker compose config` (no container, volume or network is
#    created, and no Docker daemon resource is touched):
#      - a missing or empty DB_PASSWORD is rejected;
#      - with a throwaway value, every published port is bound to 127.0.0.1.
#    An empty --env-file is passed, so a developer's real .env is never read. Resolved configuration is
#    never printed.
# Exit status: 0 = pass, 1 = violation, 2 = environment error.
set -eu

cd "${1:-.}"
COMPOSE_FILE="document-streaming-ingestion-service/docker-compose.yaml"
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
  if grep -Eq '\$\{DB_PASSWORD(-|:[^?])' "$f"; then
    fail "DB_PASSWORD has a fallback default in $f"
  fi
  case "$f" in
    *.properties)
      if grep -Eq '^[[:space:]]*spring\.datasource\.password[[:space:]]*=' "$f" \
         && ! grep -Eq '^[[:space:]]*spring\.datasource\.password[[:space:]]*=[[:space:]]*\$\{DB_PASSWORD\}[[:space:]]*$' "$f"; then
        fail "spring.datasource.password must be exactly \${DB_PASSWORD} in $f"
      fi ;;
    *compose*.yml|*compose*.yaml)
      if grep -Eq '^[[:space:]]*POSTGRES_PASSWORD:' "$f" \
         && ! grep -Eq '^[[:space:]]*POSTGRES_PASSWORD:[[:space:]]*\$\{DB_PASSWORD:\?' "$f"; then
        fail "POSTGRES_PASSWORD must use \${DB_PASSWORD:?...} in $f"
      fi ;;
    *.env.example)
      if grep -Eq '^[[:space:]]*DB_PASSWORD=[^[:space:]#]' "$f"; then
        fail "DB_PASSWORD must be an empty placeholder in $f"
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
  project="rag-m11a-static-config-check"

  if env -u DB_PASSWORD docker compose --env-file "$empty_env" -p "$project" -f "$COMPOSE_FILE" config >/dev/null 2>&1; then
    fail "compose accepted a missing DB_PASSWORD"
  else
    echo "compose: missing DB_PASSWORD rejected"
  fi
  if DB_PASSWORD="" docker compose --env-file "$empty_env" -p "$project" -f "$COMPOSE_FILE" config >/dev/null 2>&1; then
    fail "compose accepted an empty DB_PASSWORD"
  else
    echo "compose: empty DB_PASSWORD rejected"
  fi

  resolved=$(mktemp)
  if DB_PASSWORD="static-check-throwaway" docker compose --env-file "$empty_env" -p "$project" -f "$COMPOSE_FILE" config --format json > "$resolved" 2>/dev/null; then
    if "$PY" - "$resolved" <<'PYEOF'
import json, sys
cfg = json.load(open(sys.argv[1], encoding="utf-8"))
bad, seen = [], 0
for name, svc in (cfg.get("services") or {}).items():
    for port in svc.get("ports") or []:
        seen += 1
        if port.get("host_ip") != "127.0.0.1":
            bad.append(f"{name}: published={port.get('published')} host_ip={port.get('host_ip')!r}")
if seen == 0:
    print("compose: no published ports found"); sys.exit(1)
for b in bad:
    print("compose: non-loopback port binding " + b)
print(f"compose: {seen} published port(s), all bound to 127.0.0.1" if not bad else "")
sys.exit(1 if bad else 0)
PYEOF
    then :; else fail "compose publishes a port beyond 127.0.0.1"; fi
  else
    fail "compose config failed with a throwaway DB_PASSWORD"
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
