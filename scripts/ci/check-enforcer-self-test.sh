#!/usr/bin/env bash
# Negative self-test of the Enforcer dependency gate (M1.4, SEC-004b / ARCH-002). Each fixture must be
# rejected in `validate` by the named rule; a fixture that builds, or fails for another reason, fails
# this script. The positive control is the root reactor build, which runs the same rules.
# Usage: scripts/ci/check-enforcer-self-test.sh [maven command, default ./mvnw]
set -euo pipefail
MVN=${1:-./mvnw}
root=$(cd "$(dirname "$0")/../.." && pwd)
fixtures="$root/scripts/ci/enforcer-fixtures"
status=0
check() {
    local name=$1 rule=$2 expect=$3 log
    log=$(mktemp)
    if $MVN -B -ntp -f "$fixtures/$name/pom.xml" validate >"$log" 2>&1; then
        echo "FAIL $name: the build succeeded, the $rule rule did not reject it"; status=1
    elif ! grep -q "$rule" "$log" || ! grep -q -- "$expect" "$log"; then
        echo "FAIL $name: the build failed, but not through $rule ($expect)"; tail -40 "$log"; status=1
    else
        echo "ok   $name rejected by $rule"
    fi
    rm -f "$log"
}
check removed-dependency BannedDependencies "poi-ooxml-schemas"
check guava-jre BannedDependencies "guava:jar:32.1.3-jre"
check duplicate-classes BanDuplicateClasses "javax.annotation"
exit $status
