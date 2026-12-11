#!/usr/bin/env python3
"""npm advisory gate for chat-ui (M1.4, SEC-004b, AC-M1.4-03 evidence).

Fails on every High or Critical advisory reported by `npm audit --json`, except advisories covered by an
owner-approved bounded exception in scripts/ci/npm-audit-exceptions.json. An exception covers an advisory
only when ALL of these hold:
  * the advisory id is listed and is reported on the listed package;
  * the lockfile installs that package exactly once, at the listed version;
  * the package is required only by the listed dependents (exact name@version), checked transitively as listed;
  * today (UTC) is not after the expiry date, and the named package has not reached the major version that
    ends the exception (DR-TAR-01: verified Angular 22 remediation or 2027-03-11, whichever comes first).
Moderate and lower advisories are reported, not enforced (`npm audit --audit-level=high`). A missing or
malformed audit report fails. There is no blanket suppression.

Usage: check-npm-audit.py <audit.json> <package-lock.json> [--exceptions FILE] [--today YYYY-MM-DD]
       check-npm-audit.py --self-test     (seeded reports that must fail, and the approved case that must pass)
"""
import copy
import datetime
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
DEFAULT_EXCEPTIONS = os.path.join(HERE, 'npm-audit-exceptions.json')
ENFORCED = {'high', 'critical'}


def advisory_id(source):
    url = source.get('url') or ''
    return url.rstrip('/').rsplit('/', 1)[-1] if url else str(source.get('source'))


def dependents(lock, path):
    """name@version of every lockfile package that declares a dependency on the package at `path`."""
    name = path.rsplit('node_modules/', 1)[-1]
    found = []
    for key, meta in lock.get('packages', {}).items():
        deps = {}
        for field in ('dependencies', 'optionalDependencies', 'peerDependencies'):
            deps.update(meta.get(field) or {})
        if name in deps and key != path:
            found.append(f"{key or '(root)'}@{meta.get('version', '?')}")
    return sorted(found)


def installed(lock, name):
    return {key: meta.get('version') for key, meta in lock.get('packages', {}).items()
            if key == f'node_modules/{name}' or key.endswith(f'/node_modules/{name}')}


def exception_problems(exc, lock, today):
    """Why the exception does not apply to this lockfile/date (empty list: it applies)."""
    problems = []
    if today > datetime.date.fromisoformat(exc['expires']):
        problems.append(f"{exc['id']} expired on {exc['expires']}")
    limit = exc.get('expires_when_package_major_at_least')
    if limit:
        for key, version in installed(lock, limit['package']).items():
            if version and int(version.split('.')[0]) >= limit['major']:
                problems.append(f"{exc['id']} ended: {limit['package']} {version} reached major {limit['major']}")
    copies = installed(lock, exc['package'])
    if copies != {f"node_modules/{exc['package']}": exc['version']}:
        problems.append(f"{exc['id']} covers exactly one {exc['package']}@{exc['version']}; the lockfile has {copies}")
    for path, expected in exc.get('dependents', {}).items():
        actual = dependents(lock, path)
        if actual != sorted(expected):
            problems.append(f"{exc['id']}: {path} is required by {actual}, approved only for {sorted(expected)}")
    return problems


def check(audit, lock, exceptions, today):
    """Returns (violations, waived, reported_moderate)."""
    if not isinstance(audit, dict) or 'vulnerabilities' not in audit or 'metadata' not in audit:
        return ['the npm audit report is missing or malformed (did `npm audit --json` reach the registry?)'], [], []
    violations, waived, moderate = [], [], []
    applicable = {}
    for exc in exceptions:
        problems = exception_problems(exc, lock, today)
        if problems:
            violations.extend(f'exception not applicable: {p}' for p in problems)
        else:
            applicable[exc['id']] = exc
    for name, vuln in sorted(audit['vulnerabilities'].items()):
        for source in vuln.get('via', []):
            if not isinstance(source, dict):
                continue  # inherited through a dependency; the advisory itself is checked on that package
            gid, severity = advisory_id(source), (source.get('severity') or '').lower()
            entry = f'{gid} ({severity}) on {name} {vuln.get("range", "")}'.strip()
            covering = [e for e in applicable.values() if e['package'] == name and gid in e['advisories']]
            if covering:
                waived.append(f'{entry} [waived by {covering[0]["id"]}, expires {covering[0]["expires"]}]')
            elif severity in ENFORCED:
                violations.append(entry)
            else:
                moderate.append(entry)
    return violations, waived, moderate


def load_exceptions(path):
    with open(path, encoding='utf-8') as f:
        return json.load(f)['exceptions']


def run(audit_path, lock_path, exceptions_path, today):
    with open(audit_path, encoding='utf-8') as f:
        try:
            audit = json.load(f)
        except json.JSONDecodeError:
            audit = None
    with open(lock_path, encoding='utf-8') as f:
        lock = json.load(f)
    violations, waived, moderate = check(audit, lock, load_exceptions(exceptions_path), today)
    for w in waived:
        print(f'WAIVED   {w}')
    for m in moderate:
        print(f'REPORTED {m}')
    for v in violations:
        print(f'FAIL     {v}')
    print(f'npm advisory gate: {len(violations)} violation(s), {len(waived)} waived, {len(moderate)} moderate or lower reported')
    return 1 if violations else 0


# ---------------------------------------------------------------------------------------------- self-test
def _lock(tar_version='7.5.24', tar_dependents=None, cli='20.3.43', extra=None):
    packages = {
        '': {'name': 'chat-ui', 'devDependencies': {'@angular/cli': cli}},
        'node_modules/@angular/cli': {'version': cli, 'dependencies': {'pacote': '21.5.1'}},
        'node_modules/pacote': {'version': '21.5.1', 'dependencies': {'tar': '^7.4.3', '@npmcli/run-script': '^10.0.0'}},
        'node_modules/@npmcli/run-script': {'version': '10.0.4', 'dependencies': {'node-gyp': '^12.1.0'}},
        'node_modules/node-gyp': {'version': '12.4.0', 'dependencies': {'tar': '^7.5.4'}},
        'node_modules/tar': {'version': tar_version},
    }
    for key, meta in (tar_dependents or {}).items():
        packages[key] = meta
    packages.update(extra or {})
    return {'lockfileVersion': 3, 'packages': packages}


def _audit(exceptions, extra=None):
    ids = exceptions[0]['advisories']
    vulns = {'tar': {'name': 'tar', 'severity': 'high', 'isDirect': False, 'range': '<=8.0.1', 'effects': [],
                     'via': [{'source': i, 'url': f'https://github.com/advisories/{i}', 'severity':
                              'moderate' if i == 'GHSA-p96f-8xj2-g85p' else 'high'} for i in ids]},
             'glob': {'name': 'glob', 'severity': 'moderate', 'range': '<=14.0.5', 'effects': [],
                      'via': [{'source': 1, 'url': 'https://github.com/advisories/GHSA-qxr8-q827-836c',
                               'severity': 'moderate'}]}}
    vulns.update(extra or {})
    return {'auditReportVersion': 2, 'vulnerabilities': vulns, 'metadata': {'vulnerabilities': {}}}


def self_test():
    exceptions = load_exceptions(DEFAULT_EXCEPTIONS)
    assert len(exceptions[0]['advisories']) == 22 and len(set(exceptions[0]['advisories'])) == 22
    today = datetime.date(2026, 12, 11)
    new_high = {'source': 9, 'url': 'https://github.com/advisories/GHSA-zzzz-zzzz-zzzz', 'severity': 'high'}
    cases = [
        ('approved DR-TAR-01 state passes', _audit(exceptions), _lock(), today, True),
        ('a new High advisory on another package fails',
         _audit(exceptions, {'vite': {'name': 'vite', 'severity': 'high', 'range': '<7', 'via': [new_high]}}),
         _lock(), today, False),
        ('a Critical advisory fails',
         _audit(exceptions, {'x': {'name': 'x', 'severity': 'critical', 'range': '*',
                                   'via': [dict(new_high, severity='critical')]}}), _lock(), today, False),
        ('an unlisted High advisory on tar fails',
         _audit(exceptions, {'tar': dict(_audit(exceptions)['vulnerabilities']['tar'],
                                         via=_audit(exceptions)['vulnerabilities']['tar']['via'] + [new_high])}),
         _lock(), today, False),
        ('a listed advisory on another package fails',
         _audit(exceptions, {'minipass': {'name': 'minipass', 'severity': 'high', 'range': '*',
                                          'via': [{'source': 2, 'url': 'https://github.com/advisories/GHSA-25mm-r35j-6hgm',
                                                   'severity': 'high'}]}}), _lock(), today, False),
        ('another tar version fails', _audit(exceptions), _lock(tar_version='7.5.25'), today, False),
        ('a third dependent path to tar fails', _audit(exceptions),
         _lock(extra={'node_modules/cacache': {'version': '20.0.0', 'dependencies': {'tar': '^7.0.0'}}}), today, False),
        ('a second tar copy fails', _audit(exceptions),
         _lock(extra={'node_modules/foo/node_modules/tar': {'version': '6.2.1'}}), today, False),
        ('the exception expires after 2027-03-11', _audit(exceptions), _lock(), datetime.date(2027, 3, 12), False),
        ('the exception ends at Angular CLI 22', _audit(exceptions), _lock(cli='22.0.0'), today, False),
        ('a malformed report fails', {'error': 'ENOTFOUND registry'}, _lock(), today, False),
    ]
    failed = 0
    for name, audit, lock, day, should_pass in cases:
        violations, _, _ = check(copy.deepcopy(audit), lock, exceptions, day)
        ok = (not violations) == should_pass
        failed += not ok
        print(f"{'ok  ' if ok else 'FAIL'} {name}" + ('' if ok else f': violations={violations}'))
    print(f'npm advisory gate self-test: {len(cases) - failed}/{len(cases)} cases behaved as required')
    return 1 if failed else 0


def main(argv):
    if argv[1:2] == ['--self-test']:
        return self_test()
    args, exceptions_path, today = [], DEFAULT_EXCEPTIONS, datetime.datetime.now(datetime.timezone.utc).date()
    it = iter(argv[1:])
    for a in it:
        if a == '--exceptions':
            exceptions_path = next(it)
        elif a == '--today':
            today = datetime.date.fromisoformat(next(it))
        else:
            args.append(a)
    if len(args) != 2:
        print(__doc__)
        return 2
    return run(args[0], args[1], exceptions_path, today)


if __name__ == '__main__':
    sys.exit(main(sys.argv))
