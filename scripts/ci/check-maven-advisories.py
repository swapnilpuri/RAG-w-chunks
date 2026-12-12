#!/usr/bin/env python3
"""Maven advisory gate (M1.4, SEC-004b, AC-M1.4-03 evidence).

Reads the resolved dependency lists of the reactor modules (`mvn dependency:list -DoutputFile=...`, all scopes),
queries the OSV database (https://api.osv.dev, ecosystem Maven) for every coordinate, and fails when any
advisory is High or Critical, or when its severity cannot be determined (fail closed). No Maven exception is
approved, so there is no allow-list. Only public package coordinates are sent.

Usage: check-maven-advisories.py [--report FILE] <dependency-list.txt>...
       check-maven-advisories.py --self-test        (offline: decision logic on canned OSV records)
       check-maven-advisories.py --seeded-self-test  (online: a known-vulnerable coordinate must fail)
"""
import json
import re
import sys
import urllib.request

OSV = 'https://api.osv.dev/v1'
ENFORCED = {'HIGH', 'CRITICAL'}
LINE = re.compile(r'^\s*([\w.\-]+):([\w.\-]+):[\w.\-]+(?::[\w.\-]+)?:([\w.\-+]+):(compile|runtime|test|provided|system|import)\b')
# Seeded negative fixture: commons-compress 1.20 has High advisories (e.g. CVE-2021-35515/35516/35517/36090).
SEEDED = 'org.apache.commons:commons-compress:1.20'


def parse(paths):
    coords = set()
    for path in paths:
        with open(path, encoding='utf-8') as f:
            for line in f:
                m = LINE.match(line)
                if m:
                    coords.add(f'{m.group(1)}:{m.group(2)}:{m.group(3)}')
    return sorted(coords)


def _post(url, payload):
    req = urllib.request.Request(url, data=json.dumps(payload).encode(), headers={'Content-Type': 'application/json'})
    with urllib.request.urlopen(req, timeout=120) as r:
        return json.load(r)


def _get(url):
    with urllib.request.urlopen(url, timeout=60) as r:
        return json.load(r)


def query(coords):
    """{coordinate: [vulnerability record, ...]} from OSV."""
    found = {}
    for i in range(0, len(coords), 500):
        chunk = coords[i:i + 500]
        q = {'queries': [{'package': {'ecosystem': 'Maven', 'name': c.rsplit(':', 1)[0]}, 'version': c.rsplit(':', 1)[1]}
                         for c in chunk]}
        results = _post(f'{OSV}/querybatch', q)['results']
        if len(results) != len(chunk):
            raise RuntimeError('OSV returned an unexpected number of results')
        for c, res in zip(chunk, results):
            ids = [v['id'] for v in res.get('vulns', [])]
            if res.get('next_page_token'):
                raise RuntimeError(f'OSV paginated the results for {c}; refusing a partial answer')
            found[c] = [_get(f'{OSV}/vulns/{vid}') for vid in ids]
    return found


def severity(record):
    sev = ((record.get('database_specific') or {}).get('severity') or '').upper()
    return sev or 'UNKNOWN'


def evaluate(found):
    violations, reported = [], []
    for coord, records in sorted(found.items()):
        for rec in records:
            sev = severity(rec)
            aliases = ','.join(a for a in rec.get('aliases', []) if a.startswith('CVE')) or '-'
            entry = f"{coord}: {rec['id']} ({aliases}) {sev} {(rec.get('summary') or '')[:90]}"
            (violations if sev in ENFORCED or sev == 'UNKNOWN' else reported).append(entry)
    return violations, reported


def self_test():
    rec = lambda i, s: {'id': i, 'aliases': ['CVE-0000-0001'], 'database_specific': ({'severity': s} if s else {}),
                        'summary': 'canned'}
    cases = [
        ('no advisories pass', {'a:b:1': []}, True),
        ('a Moderate advisory is reported, not enforced', {'a:b:1': [rec('GHSA-m', 'MODERATE')]}, True),
        ('a High advisory fails', {'a:b:1': [rec('GHSA-h', 'HIGH')]}, False),
        ('a Critical advisory fails', {'a:b:1': [], 'c:d:2': [rec('GHSA-c', 'CRITICAL')]}, False),
        ('an advisory without severity fails closed', {'a:b:1': [rec('OSV-x', None)]}, False),
    ]
    sample = 'org.apache.poi:poi:jar:5.5.1:compile -- module org.apache.poi [auto]\n' \
             '   com.google.guava:guava:jar:33.8.0-android:compile\n' \
             '   org.example:x:jar:tests:1.0:test\nThe following files have been resolved:\n'
    parsed = []
    import tempfile, os
    with tempfile.NamedTemporaryFile('w', delete=False, suffix='.txt', encoding='utf-8') as f:
        f.write(sample)
    try:
        parsed = parse([f.name])
    finally:
        os.unlink(f.name)
    failed = 0
    expected = ['com.google.guava:guava:33.8.0-android', 'org.apache.poi:poi:5.5.1', 'org.example:x:1.0']
    ok = parsed == expected
    failed += not ok
    print(f"{'ok  ' if ok else 'FAIL'} dependency:list lines are parsed (got {parsed})")
    for name, found, should_pass in cases:
        violations, _ = evaluate(found)
        ok = (not violations) == should_pass
        failed += not ok
        print(f"{'ok  ' if ok else 'FAIL'} {name}")
    print(f'Maven advisory gate self-test: {len(cases) + 1 - failed}/{len(cases) + 1} cases behaved as required')
    return 1 if failed else 0


def seeded_self_test():
    violations, _ = evaluate(query([SEEDED]))
    for v in violations:
        print(f'seeded: {v}')
    if not violations:
        print(f'FAIL seeded self-test: {SEEDED} was not rejected (OSV unreachable or the gate is broken)')
        return 1
    print(f'Maven advisory gate seeded self-test: {SEEDED} rejected with {len(violations)} High/Critical advisories')
    return 0


def main(argv):
    if argv[1:2] == ['--self-test']:
        return self_test()
    if argv[1:2] == ['--seeded-self-test']:
        return seeded_self_test()
    args, report = list(argv[1:]), None
    if args[:1] == ['--report']:
        report, args = args[1], args[2:]
    if not args:
        print(__doc__)
        return 2
    coords = parse(args)
    if not coords:
        print('FAIL no coordinates were parsed from the dependency lists')
        return 1
    found = query(coords)
    violations, reported = evaluate(found)
    if report:
        with open(report, 'w', encoding='utf-8') as f:
            json.dump({c: [{'id': r['id'], 'severity': severity(r)} for r in rs] for c, rs in found.items()}, f, indent=1)
    for r in reported:
        print(f'REPORTED {r}')
    for v in violations:
        print(f'FAIL     {v}')
    print(f'Maven advisory gate: {len(coords)} coordinates, {len(violations)} High/Critical/unknown, {len(reported)} lower reported')
    return 1 if violations else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
