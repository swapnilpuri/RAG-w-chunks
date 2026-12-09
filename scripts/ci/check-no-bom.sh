#!/usr/bin/env sh
# check-no-bom.sh - reject tracked text files that start with a UTF-8 byte-order mark.
#
# M1.1-A, DEF-001 (preventive control). Source convention: UTF-8 without BOM (.editorconfig).
#
# Usage:
#   scripts/ci/check-no-bom.sh [REPO_DIR]     check the tracked files of REPO_DIR (default: .)
#   scripts/ci/check-no-bom.sh --self-test    run the built-in self-test in a temporary git repo
#
# Behaviour:
#   - Only files tracked by git are checked (generated artifacts such as target/ are never seen).
#   - Only text file types listed in is_text_path() are checked; binary documents (pdf, docx,
#     xlsx, png, ...) are never inspected, so they cannot produce false positives.
#   - Only the first three bytes are read. Offending paths are printed; file contents never are.
#   - Paths listed in scripts/ci/bom-allowlist.txt are known, tracked exceptions (DEF-020,
#     synthetic-data, owned by M1.2). An allow-listed path that no longer starts with a BOM, or no
#     longer exists, is also an error, so the list can only shrink deliberately.
#   - Exit status: 0 = clean, 1 = violations found, 2 = usage or environment error.
set -eu

ALLOWLIST_REL="scripts/ci/bom-allowlist.txt"

is_text_path() {
  case "$1" in
    *.java|*.kt|*.xml|*.properties|*.sql|*.yml|*.yaml|*.json|*.jsonl|*.sh|*.cmd|*.bat|*.ps1|\
    *.st|*.ts|*.js|*.mjs|*.html|*.css|*.scss|*.md|*.txt|*.csv|*.puml|*.svg|*.py|*.toml|*.ini|\
    *.env.example|*.editorconfig|*.gitattributes|*.gitignore|*/mvnw|mvnw|*Dockerfile|*.conf)
      return 0 ;;
    *)
      return 1 ;;
  esac
}

starts_with_bom() {
  # od prints the first three bytes as hex; compare without relying on GNU-only options.
  [ "$(head -c 3 "$1" | od -An -tx1 | tr -d ' \n')" = "efbbbf" ]
}

is_allowlisted() {
  [ -f "$ALLOWLIST" ] || return 1
  grep -v '^[[:space:]]*#' "$ALLOWLIST" | grep -Fqx -- "$1"
}

run_check() {
  repo_dir=$1
  if ! git -C "$repo_dir" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    echo "check-no-bom: '$repo_dir' is not a git work tree" >&2
    return 2
  fi
  repo_root=$(git -C "$repo_dir" rev-parse --show-toplevel)
  ALLOWLIST="$repo_root/$ALLOWLIST_REL"
  violations=0
  checked=0
  allowed=0
  list_file=$(mktemp)
  git -C "$repo_root" ls-files > "$list_file"
  while IFS= read -r path; do
    [ -n "$path" ] || continue
    is_text_path "$path" || continue
    [ -f "$repo_root/$path" ] || continue
    checked=$((checked + 1))
    if starts_with_bom "$repo_root/$path"; then
      if is_allowlisted "$path"; then
        allowed=$((allowed + 1))
      else
        echo "BOM: $path"
        violations=$((violations + 1))
      fi
    fi
  done < "$list_file"
  rm -f "$list_file"

  if [ -f "$ALLOWLIST" ]; then
    stale_file=$(mktemp)
    grep -v '^[[:space:]]*#' "$ALLOWLIST" | grep -v '^[[:space:]]*$' > "$stale_file" || true
    while IFS= read -r path; do
      if [ ! -f "$repo_root/$path" ]; then
        echo "STALE-ALLOWLIST (missing): $path"
        violations=$((violations + 1))
      elif ! starts_with_bom "$repo_root/$path"; then
        echo "STALE-ALLOWLIST (no BOM any more, remove it from $ALLOWLIST_REL): $path"
        violations=$((violations + 1))
      fi
    done < "$stale_file"
    rm -f "$stale_file"
  fi

  echo "check-no-bom: checked=$checked allow-listed=$allowed violations=$violations"
  [ "$violations" -eq 0 ] && return 0 || return 1
}

expect() {
  # expect <description> <expected-exit> <command...>
  desc=$1; want=$2; shift 2
  set +e
  "$@" >"$SELFTEST_DIR/out.txt" 2>&1
  got=$?
  set -e
  if [ "$got" -eq "$want" ]; then
    echo "  ok   - $desc (exit $got)"
  else
    echo "  FAIL - $desc (expected exit $want, got $got)"
    sed 's/^/         /' "$SELFTEST_DIR/out.txt"
    SELFTEST_FAILURES=$((SELFTEST_FAILURES + 1))
  fi
}

self_test() {
  SELFTEST_DIR=$(mktemp -d)
  SELFTEST_FAILURES=0
  trap 'rm -rf "$SELFTEST_DIR"' EXIT
  repo="$SELFTEST_DIR/repo"
  mkdir -p "$repo/src" "$repo/scripts/ci" "$repo/synthetic"
  git -C "$repo" init -q
  git -C "$repo" config core.autocrlf false
  # Valid UTF-8 without BOM, including legitimate non-ASCII characters (é, ü, —, ✓).
  printf 'package demo;\nclass Valid {}\n' > "$repo/src/Valid.java"
  printf 'package demo;\n// Caf\303\251 \303\274ber \342\200\224 \342\234\223\nclass NonAscii { String s = "\303\251"; }\n' > "$repo/src/NonAscii.java"
  # Binary documents whose first bytes happen to be EF BB BF must not be reported.
  printf '\357\273\277binary\000\001\002' > "$repo/synthetic/report.pdf"
  printf '\357\273\277PK\003\004' > "$repo/synthetic/sheet.xlsx"
  # An untracked BOM file is ignored (only tracked files are checked).
  printf '\357\273\277class Untracked {}\n' > "$repo/src/Untracked.java"
  git -C "$repo" add src/Valid.java src/NonAscii.java synthetic/report.pdf synthetic/sheet.xlsx
  expect "valid UTF-8, non-ASCII and binary files pass" 0 run_check "$repo"

  # A tracked Java source with an injected leading BOM is rejected.
  printf '\357\273\277package demo;\nclass Bom {}\n' > "$repo/src/Bom.java"
  git -C "$repo" add src/Bom.java
  expect "injected leading BOM in a Java source is rejected" 1 run_check "$repo"
  run_check "$repo" > "$SELFTEST_DIR/report.txt" 2>&1 || true
  if grep -Fqx "BOM: src/Bom.java" "$SELFTEST_DIR/report.txt" && ! grep -q "class Bom" "$SELFTEST_DIR/report.txt"; then
    echo "  ok   - offending path reported without file contents"
  else
    echo "  FAIL - report must name src/Bom.java and must not print file contents"
    SELFTEST_FAILURES=$((SELFTEST_FAILURES + 1))
  fi

  # Allow-listed known exception passes; a stale allow-list entry fails.
  printf '# known exceptions\nsrc/Bom.java\n' > "$repo/$ALLOWLIST_REL"
  expect "allow-listed BOM file passes" 0 run_check "$repo"
  printf 'package demo;\nclass Bom {}\n' > "$repo/src/Bom.java"
  expect "stale allow-list entry (BOM removed) fails" 1 run_check "$repo"
  printf 'src/Missing.java\n' > "$repo/$ALLOWLIST_REL"
  expect "stale allow-list entry (file missing) fails" 1 run_check "$repo"
  rm -f "$repo/$ALLOWLIST_REL"

  # A BOM in a configuration file is rejected as well.
  printf '\357\273\277server.port=1\n' > "$repo/src/application.properties"
  git -C "$repo" add src/application.properties
  expect "leading BOM in a .properties file is rejected" 1 run_check "$repo"

  expect "non-repository directory is a usage error" 2 run_check "$SELFTEST_DIR/not-a-repo-$$"

  if [ "$SELFTEST_FAILURES" -eq 0 ]; then
    echo "check-no-bom self-test: PASS"
    return 0
  fi
  echo "check-no-bom self-test: FAIL ($SELFTEST_FAILURES)"
  return 1
}

case "${1:-}" in
  --self-test) self_test ;;
  -h|--help) sed -n '2,22p' "$0" ;;
  *) run_check "${1:-.}" ;;
esac
