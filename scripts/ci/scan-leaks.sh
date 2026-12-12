#!/usr/bin/env bash
# Secret scan of the working tree (M1.4, SEC-004b): gitleaks, pinned by image digest, no network, read-only
# mount, configuration .gitleaks.toml. The self-test first plants a freshly generated token of a known
# format (never committed) in a temporary directory and requires gitleaks to report it.
# Usage: scripts/ci/scan-leaks.sh [directory, default .]   (run before build outputs exist)
set -euo pipefail
export MSYS_NO_PATHCONV=1
IMAGE="ghcr.io/gitleaks/gitleaks@sha256:c00b6bd0aeb3071cbcb79009cb16a60dd9e0a7c60e2be9ab65d25e6bc8abbb7f" # v8.30.1
hostpath() { if command -v cygpath >/dev/null; then cygpath -m "$1"; else printf '%s' "$1"; fi; }  # Git Bash
root=$(hostpath "$(cd "${1:-.}" && pwd)")
config="$root/.gitleaks.toml"
[ -f "$config" ] || { echo "secrets: $config is missing" >&2; exit 2; }
scan() { docker run --rm --network none -v "$1:/src:ro" -v "$config:/config/gitleaks.toml:ro" "$IMAGE" \
  dir /src --config /config/gitleaks.toml --no-banner --redact --exit-code 1; }

seed=$(mktemp -d)
trap 'rm -rf "$seed"' EXIT
token="ghp_$(LC_ALL=C tr -dc 'A-Za-z0-9' < /dev/urandom | head -c 36 || true)"
printf 'github_token = "%s"\n' "$token" > "$seed/planted.env"
if scan "$(hostpath "$seed")" > "$seed/out.log" 2>&1; then
  cat "$seed/out.log"; echo "secrets: FAIL self-test: a planted GitHub token was not detected"; exit 1
fi
grep -q "leaks found" "$seed/out.log" || { cat "$seed/out.log"; echo "secrets: FAIL self-test: gitleaks failed for another reason"; exit 1; }
echo "secrets: self-test ok (planted token detected)"

scan "$root"
echo "secrets: no leaks in $root"
