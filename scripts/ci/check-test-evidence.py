#!/usr/bin/env python3
"""Check root-reactor test evidence (M1.1-A, TEST-004a / TEST-003 / AC-M1.4-04; DB lane M1.1-B).

Usage: check-test-evidence.py BUILD_LOG MODULE [MODULE ...]
       check-test-evidence.py --db-it DB_IT_LOG MODULE=CLASS[,CLASS...] [MODULE=CLASS[,CLASS...] ...]

Hermetic lane (first form):

* Every MODULE must have Surefire XML reports with at least one test, and zero failures, errors and
  skipped tests across all modules (a skipped hermetic test would hide missing isolation).
* Every outbound name lookup the hermetic test resolver denied (lines starting with
  HERMETIC-EGRESS-DENIED in BUILD_LOG) must belong to the deliberate probe set exercised by the
  isolation tests. Any other denied host means application code under test tried to reach the
  network, and fails the check.

Database integration lane (--db-it, Failsafe reports of the disposable-database lane):
* Every MODULE must have Failsafe XML reports with at least one test, every listed CLASS must have run
  with at least one test, and there must be zero failures, errors and skipped tests.
* Network-boundary evidence (REV-A-05 attribution): every DB-IT-EGRESS-PROBE line must come from the
  IntegrationNetworkBoundaryIT report; there must be a REACHABLE fixture-database probe (positive
  connectivity), at least 8 BLOCKED direct-IP probes and at least 2 BLOCKED DNS probes (negative
  egress), and no probe of an external target may report anything but BLOCKED.
* Any HERMETIC-EGRESS-DENIED line in DB_IT_LOG must belong to the deliberate probe set.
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


PROBE = re.compile(r"DB-IT-EGRESS-PROBE target=(\S+) result=(\S+)")
PROBE_OWNER = "IntegrationNetworkBoundaryIT"


def suites_of(module, reports):
    for path in sorted(glob.glob(os.path.join(module, "target", reports, "TEST-*.xml"))):
        root = ET.parse(path).getroot()
        for suite in ([root] if root.tag == "testsuite" else root.findall("testsuite")):
            yield suite


def module_totals(module, reports="surefire-reports"):
    totals = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0, "suites": 0}
    for path in glob.glob(os.path.join(module, "target", reports, "TEST-*.xml")):
        root = ET.parse(path).getroot()
        suites = [root] if root.tag == "testsuite" else root.findall("testsuite")
        for suite in suites:
            totals["suites"] += 1
            for key in ("tests", "failures", "errors", "skipped"):
                totals[key] += int(suite.get(key, "0"))
    return totals


def denied_lookups(log_path):
    denied = []
    with open(log_path, encoding="utf-8", errors="replace") as log:
        for line in log:
            match = re.search(r"HERMETIC-EGRESS-DENIED host=(\S+)", line)
            if match:
                denied.append(match.group(1).lower())
    return denied


def main_db_it(log_path, specs):
    problems = []
    probes = []  # (suite class, target, result)
    print(f"{'module':45} {'suites':>6} {'tests':>6} {'fail':>5} {'err':>5} {'skip':>5}")
    for spec in specs:
        module, _, classes = spec.partition("=")
        required = [c for c in classes.split(",") if c]
        t = module_totals(module, "failsafe-reports")
        print(f"{module:45} {t['suites']:>6} {t['tests']:>6} {t['failures']:>5} {t['errors']:>5} {t['skipped']:>5}")
        if t["tests"] == 0:
            problems.append(f"{module}: no Failsafe test results found")
        for key in ("failures", "errors", "skipped"):
            if t[key]:
                problems.append(f"{module}: {t[key]} {key}")
        ran = {}
        for suite in suites_of(module, "failsafe-reports"):
            name = suite.get("name", "")
            ran[name.rsplit(".", 1)[-1]] = int(suite.get("tests", "0"))
            texts = [e.text or "" for e in suite.iter() if e.tag in ("system-out", "system-err")]
            for text in texts:
                for match in PROBE.finditer(text):
                    probes.append((name.rsplit(".", 1)[-1], match.group(1), match.group(2)))
        for cls in required:
            if ran.get(cls, 0) == 0:
                problems.append(f"{module}: required integration test class {cls} did not run")
    foreign = sorted({p[0] for p in probes if p[0] != PROBE_OWNER})
    for owner in foreign:
        problems.append(f"DB-IT-EGRESS-PROBE lines attributed to {owner}, expected only {PROBE_OWNER}")
    reachable = [p for p in probes if p[1].startswith("fixture-db:") and p[2] == "REACHABLE"]
    direct = [p for p in probes if re.match(r"^\d+\.\d+\.\d+\.\d+:\d+$", p[1])]
    dns = [p for p in probes if p[1].startswith("dns:")]
    leaked = [p for p in direct + dns if not p[2].startswith("BLOCKED")]
    print(f"db lane probes ({PROBE_OWNER}): fixture reachable={len(reachable)}, "
          f"direct-IP blocked={len(direct) - len([p for p in direct if p in leaked])}/{len(direct)}, "
          f"DNS blocked={len(dns) - len([p for p in dns if p in leaked])}/{len(dns)}")
    if not reachable:
        problems.append("no positive fixture-database connectivity probe")
    if len(direct) < 8:
        problems.append(f"expected at least 8 direct-IP egress probes, found {len(direct)}")
    if len(dns) < 2:
        problems.append(f"expected at least 2 DNS egress probes, found {len(dns)}")
    for p in leaked:
        problems.append(f"egress probe {p[1]} was not blocked: {p[2]}")
    unexpected = sorted({h for h in denied_lookups(log_path) if not EXPECTED_DENIED.match(h)})
    for host in unexpected:
        problems.append(f"unexpected outbound name resolution attempt in the DB lane: {host}")
    for problem in problems:
        print("FAIL: " + problem)
    return 1 if problems else 0


def main(argv):
    if len(argv) >= 2 and argv[1] == "--db-it":
        if len(argv) < 4:
            print(__doc__)
            return 2
        return main_db_it(argv[2], argv[3:])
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

    denied = denied_lookups(log_path)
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
