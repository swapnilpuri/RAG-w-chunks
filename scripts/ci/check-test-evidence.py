#!/usr/bin/env python3
"""Check root-reactor test evidence (M1.1-A, TEST-004a / TEST-003 / AC-M1.4-04).

Usage: check-test-evidence.py BUILD_LOG MODULE [MODULE ...]

* Every MODULE must have Surefire XML reports with at least one test, and zero failures, errors and
  skipped tests across all modules (a skipped hermetic test would hide missing isolation).
* Every outbound name lookup the hermetic test resolver denied (lines starting with
  HERMETIC-EGRESS-DENIED in BUILD_LOG) must belong to the deliberate probe set exercised by the
  isolation tests. Any other denied host means application code under test tried to reach the
  network, and fails the check.
Prints a per-module table; never prints test output or configuration values.
"""
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

EXPECTED_DENIED = re.compile(
    r"^(generativelanguage\.googleapis\.com|aiplatform\.googleapis\.com|"
    r"us-central1-aiplatform\.googleapis\.com|oauth2\.googleapis\.com|"
    r"hermetic-probe-\d+\.invalid|debug-host\.invalid)$"
)


def module_totals(module):
    totals = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0, "suites": 0}
    for path in glob.glob(os.path.join(module, "target", "surefire-reports", "TEST-*.xml")):
        root = ET.parse(path).getroot()
        suites = [root] if root.tag == "testsuite" else root.findall("testsuite")
        for suite in suites:
            totals["suites"] += 1
            for key in ("tests", "failures", "errors", "skipped"):
                totals[key] += int(suite.get(key, "0"))
    return totals


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 2
    log_path, modules = argv[1], argv[2:]
    problems = []

    print(f"{'module':45} {'suites':>6} {'tests':>6} {'fail':>5} {'err':>5} {'skip':>5}")
    for module in modules:
        t = module_totals(module)
        print(f"{module:45} {t['suites']:>6} {t['tests']:>6} {t['failures']:>5} {t['errors']:>5} {t['skipped']:>5}")
        if t["tests"] == 0:
            problems.append(f"{module}: no Surefire test results found")
        for key in ("failures", "errors", "skipped"):
            if t[key]:
                problems.append(f"{module}: {t[key]} {key}")

    denied = []
    with open(log_path, encoding="utf-8", errors="replace") as log:
        for line in log:
            match = re.search(r"HERMETIC-EGRESS-DENIED host=(\S+)", line)
            if match:
                denied.append(match.group(1).lower())
    unexpected = sorted({h for h in denied if not EXPECTED_DENIED.match(h)})
    print(f"egress guard: {len(denied)} denied lookup(s), all from deliberate probes: {not unexpected}")
    for host in unexpected:
        problems.append(f"unexpected outbound name resolution attempt: {host}")
    if not denied:
        problems.append("no HERMETIC-EGRESS-DENIED lines found: the egress guard probes did not run")

    for problem in problems:
        print("FAIL: " + problem)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
