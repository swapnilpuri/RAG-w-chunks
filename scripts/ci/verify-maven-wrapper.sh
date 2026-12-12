#!/usr/bin/env bash
# REV-B2A-06 (post-merge correction): verify the root Maven Wrapper before the optional dependency-graph
# submission runs it.
#
#   verify-maven-wrapper.sh <absolute-repository-root>
#       Static checks: <root>/mvnw exists and is executable, and .mvn/wrapper/maven-wrapper.properties
#       pins the approved only-script distribution (Maven 3.9.12, SHA-256 checked by the wrapper).
#       Then runs "<root>/mvnw --version" and requires Apache Maven 3.9.12 from the wrapper's own
#       distribution directory (not a system Maven) on Java 21.
#   verify-maven-wrapper.sh --self-test
#       Negative controls for every static check and for the version-output check.
#
# No system Maven is used or required. The wrapper verifies the distribution's SHA-256 itself.
set -euo pipefail

EXPECTED_VERSION=3.9.12
EXPECTED_URL="https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/${EXPECTED_VERSION}/apache-maven-${EXPECTED_VERSION}-bin.zip"
EXPECTED_SHA256=305773a68d6ddfd413df58c82b3f8050e89778e777f3a745c8e5b8cbea4018ef

fail() { echo "verify-maven-wrapper: $*" >&2; return 1; }

check_static() {
  local root=$1
  local props="$root/.mvn/wrapper/maven-wrapper.properties"
  case "$root" in
    /*) ;;
    *) fail "the repository root must be an absolute path: '$root'"; return 1 ;;
  esac
  { [ -f "$root/mvnw" ] && [ -x "$root/mvnw" ]; } || { fail "$root/mvnw is missing or not executable (git mode must be 100755)"; return 1; }
  # mvnw strips whitespace from property values, so a CRLF checkout is read the same way here.
  local content
  content=$(tr -d '\r' < "$props") || { fail "cannot read $props"; return 1; }
  [ "$(grep -c '^distributionUrl=' <<<"$content")" = 1 ] || { fail "expected exactly one distributionUrl in $props"; return 1; }
  [ "$(grep -c '^distributionSha256Sum=' <<<"$content")" = 1 ] || { fail "expected exactly one distributionSha256Sum in $props"; return 1; }
  grep -qxF "distributionType=only-script" <<<"$content" || { fail "distributionType is not only-script"; return 1; }
  grep -qxF "distributionUrl=$EXPECTED_URL" <<<"$content" || { fail "distributionUrl is not the approved Maven $EXPECTED_VERSION URL"; return 1; }
  grep -qxF "distributionSha256Sum=$EXPECTED_SHA256" <<<"$content" || { fail "distributionSha256Sum is not the approved value"; return 1; }
  return 0
}

# Reads "mvnw --version" output on stdin.
check_version_output() {
  local out
  out=$(cat)
  printf '%s\n' "$out" | grep -qE "^Apache Maven ${EXPECTED_VERSION//./\\.}( |$)" \
    || { fail "the wrapper did not report Apache Maven $EXPECTED_VERSION"; return 1; }
  printf '%s\n' "$out" | grep -qE "^Maven home: .*/wrapper/dists/apache-maven-${EXPECTED_VERSION//./\\.}/[^/]+$" \
    || { fail "Maven home is not the wrapper's own $EXPECTED_VERSION distribution (system Maven?)"; return 1; }
  printf '%s\n' "$out" | grep -qE "^Java version: 21(\.|,)" \
    || { fail "the wrapper is not running on Java 21"; return 1; }
  return 0
}

self_test() {
  local tmp rc=0 n=0
  tmp=$(mktemp -d)
  trap 'rm -rf "$tmp"' RETURN

  make_fixture() {
    rm -rf "$tmp/r"; mkdir -p "$tmp/r/.mvn/wrapper"
    printf '#!/bin/sh\n' > "$tmp/r/mvnw"; chmod 755 "$tmp/r/mvnw"
    printf 'wrapperVersion=3.3.4\ndistributionType=only-script\ndistributionUrl=%s\ndistributionSha256Sum=%s\n' \
      "$EXPECTED_URL" "$EXPECTED_SHA256" > "$tmp/r/.mvn/wrapper/maven-wrapper.properties"
  }
  expect() { # expect pass|fail description command...
    local want=$1 desc=$2; shift 2
    n=$((n + 1))
    if "$@" 2>/dev/null; then got=pass; else got=fail; fi
    if [ "$got" = "$want" ]; then echo "ok $n - $desc"; else echo "NOT OK $n - $desc (expected $want, got $got)"; rc=1; fi
  }
  props="$tmp/r/.mvn/wrapper/maven-wrapper.properties"

  make_fixture; expect pass "approved fixture" check_static "$tmp/r"
  make_fixture; sed -i 's/$/\r/' "$props"; expect pass "approved fixture with CRLF line endings" check_static "$tmp/r"
  check_relative() { (cd "$tmp" && check_static r); }
  make_fixture; expect pass "relative-root control: same fixture, absolute" check_static "$tmp/r"
  make_fixture; expect fail "relative root" check_relative
  make_fixture; rm "$tmp/r/mvnw"; expect fail "missing mvnw" check_static "$tmp/r"
  make_fixture; rm "$tmp/r/mvnw"; mkdir "$tmp/r/mvnw"; expect fail "mvnw is a directory" check_static "$tmp/r"
  make_fixture; chmod 644 "$tmp/r/mvnw"; expect fail "mvnw not executable" check_static "$tmp/r"
  make_fixture; rm "$props"; expect fail "missing wrapper properties" check_static "$tmp/r"
  make_fixture; sed -i 's/3\.9\.12/3.9.11/g' "$props"; expect fail "other Maven version" check_static "$tmp/r"
  make_fixture; sed -i 's/^distributionSha256Sum=3/distributionSha256Sum=4/' "$props"; expect fail "other SHA-256" check_static "$tmp/r"
  make_fixture; sed -i '/^distributionSha256Sum=/d' "$props"; expect fail "no SHA-256" check_static "$tmp/r"
  make_fixture; sed -i 's/only-script/script/' "$props"; expect fail "other distributionType" check_static "$tmp/r"
  make_fixture; echo "distributionUrl=https://example.invalid/maven.zip" >> "$props"; expect fail "second distributionUrl" check_static "$tmp/r"
  make_fixture; echo "distributionSha256Sum=0000000000000000000000000000000000000000000000000000000000000000" >> "$props"; expect fail "second distributionSha256Sum" check_static "$tmp/r"

  good="Apache Maven 3.9.12 (abc)
Maven home: /home/runner/.m2/wrapper/dists/apache-maven-3.9.12/1a2b3c
Java version: 21.0.13, vendor: Eclipse Adoptium, runtime: /opt/java"
  expect pass "approved version output" check_version_output <<<"$good"
  expect fail "Maven 3.9.11" check_version_output <<<"${good/3.9.12 (abc)/3.9.11 (abc)}"
  expect fail "Maven 3.9.120 prefix" check_version_output <<<"${good/3.9.12 (abc)/3.9.120 (abc)}"
  expect fail "system Maven home" check_version_output <<<"${good/\/home\/runner\/.m2\/wrapper\/dists\/apache-maven-3.9.12\/1a2b3c/\/usr\/share\/maven}"
  expect fail "Java 17" check_version_output <<<"${good/21.0.13/17.0.9}"
  expect fail "Java 210 prefix" check_version_output <<<"${good/21.0.13,/210,}"
  expect fail "empty output" check_version_output <<<""

  [ "$rc" = 0 ] && echo "verify-maven-wrapper self-test: $n/$n passed" || echo "verify-maven-wrapper self-test: FAILED"
  return "$rc"
}

case "${1:-}" in
  --self-test) self_test ;;
  "") echo "usage: $0 <absolute-repository-root> | --self-test" >&2; exit 2 ;;
  *)
    root=$1
    check_static "$root"
    echo "Static checks passed: $root/mvnw is executable and pins Maven $EXPECTED_VERSION (SHA-256 $EXPECTED_SHA256)."
    out=$("$root/mvnw" -B --version)
    printf '%s\n' "$out"
    printf '%s\n' "$out" | check_version_output
    echo "The root Maven Wrapper resolves to Apache Maven $EXPECTED_VERSION from its own distribution on Java 21."
    ;;
esac
