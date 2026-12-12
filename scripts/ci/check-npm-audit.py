#!/usr/bin/env python3
"""npm advisory gate for chat-ui (M1.4, SEC-004b, AC-M1.4-03 evidence; REV-G1-02, REV-G1-03).

Fails on every High or Critical advisory reported by `npm audit --json`, except advisories covered by an
owner-approved bounded exception in scripts/ci/npm-audit-exceptions.json. Moderate and lower advisories are
reported, not enforced (`--audit-level=high` per the M1.4 plan). A missing or malformed audit report fails.
There is no blanket suppression.

Governance of the exceptions file (REV-G1-02). Every ACTIVE entry must equal, field for field, an owner-approved
record pinned in APPROVED below; an unknown id, an extra or missing advisory id, a later expiry, another package
or version, or a different ancestry fails the gate. Editing the data file alone can therefore never broaden an
exception; changing APPROVED is a reviewed code change that needs a recorded owner decision.

An ACTIVE exception waives an advisory only when ALL of these hold:
  * the advisory id is one of the approved ids, and it is reported on the approved package (both the audit
    entry and the advisory's own package name);
  * the lockfile installs that package exactly once, at the approved version;
  * the complete ancestry is exactly the approved one, from the package up to the root manifest, including the
    root field (`devDependencies` only), with every package exact name@version;
  * every package on that ancestry is development-only in the lockfile (`"dev": true`) and the root manifest's
    production `dependencies` name none of them;
  * today (UTC) is not after the expiry date, and the named package has not reached the major version that
    ends the exception (DR-TAR-01: verified Angular 22 remediation or 2027-03-11, whichever comes first).

Lifecycle (REV-G1-03). Each exception is reported with one state:
  ACTIVE            all conditions hold; listed advisories are waived.
  EXPIRED / ENDED   past the date, or the ending major version is installed; nothing is waived.
  NOT_APPLICABLE    the lockfile no longer matches (another version, copy or path); nothing is waived.
  RETIREMENT_READY  none of the listed advisories is reported any more (for example `tar` is gone after the
                    Angular 22 migration): the exception is no longer needed. This is evidence, not a failure;
                    the entry should then be moved to "retired" with the date and the evidence.
  RETIRED           listed under "retired" in the exceptions file; never waives anything.
An expired, ended, inapplicable or retired exception never waives a vulnerable dependency: the advisories it
listed are judged like any other. A remediated graph never fails merely because an exception is unused.

Pinned retirement (M2 bounded Angular remediation, 2026-12-12). A retirement is pinned in RETIRED below, like an
approval: a pinned-retired record can never be re-activated by editing the exceptions file (not even with its exact
approved fields), and the file must keep listing it under "retired" with the pinned date and its evidence.
DR-TAR-01 is RETIRED: Angular CLI 22.3.1 removed pacote and node-gyp, the lockfile has no tar, and none of its 22
advisories is reported. Its approved record stays pinned in APPROVED as the historical, reviewable record.

Usage: check-npm-audit.py <audit.json> <package-lock.json> [--exceptions FILE] [--today YYYY-MM-DD]
                          [--status-json FILE]
       check-npm-audit.py --self-test     (seeded reports that must fail, and the approved cases that must pass)
"""
import copy
import datetime
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
DEFAULT_EXCEPTIONS = os.path.join(HERE, 'npm-audit-exceptions.json')
ENFORCED = {'high', 'critical'}
ROOT = '(root)'

# The owner-approved records (DR-TAR-01: approved 2026-12-11 in the full-project activation; bounded to the
# 22 listed advisories on tar 7.5.24 in the Angular CLI 20.3.43 toolchain; expires 2027-03-11 or at Angular
# CLI 22, whichever comes first). The ancestry is the complete path set verified from chat-ui/package-lock.json
# at the M1.4 head; it narrows, never widens, the approved scope.
APPROVED = {
    'DR-TAR-01': {
        'id': 'DR-TAR-01',
        'approved': '2026-12-11',
        'package': 'tar',
        'version': '7.5.24',
        'expires': '2027-03-11',
        'expires_when_package_major_at_least': {'package': '@angular/cli', 'major': 22},
        'dev_only': True,
        'dependents': {
            'node_modules/tar': ['node_modules/node-gyp@12.4.0', 'node_modules/pacote@21.5.1'],
            'node_modules/node-gyp': ['node_modules/@npmcli/run-script@10.0.4'],
            'node_modules/@npmcli/run-script': ['node_modules/pacote@21.5.1'],
            'node_modules/pacote': ['node_modules/@angular/cli@20.3.43'],
            'node_modules/@angular/cli': ['(root)#devDependencies'],
        },
        'advisories': [
            'GHSA-25mm-r35j-6hgm', 'GHSA-343g-5v7x-x325', 'GHSA-3wwj-8j6r-q339', 'GHSA-4pf9-5fpx-xmr6',
            'GHSA-5qxq-cgm8-6j7r', 'GHSA-6wwr-g865-f46r', 'GHSA-72fp-85cc-g945', 'GHSA-7c32-79xj-j3jp',
            'GHSA-9239-v992-p74f', 'GHSA-98v3-7xjr-fg83', 'GHSA-9hmx-4f52-v64x', 'GHSA-ffhw-4r4q-5cwv',
            'GHSA-gvrf-jx37-rjv5', 'GHSA-hqgx-p3r3-2cfg', 'GHSA-jmj2-9c5q-vw73', 'GHSA-mhqm-9wj8-w7r4',
            'GHSA-mpg7-vg3p-wc3m', 'GHSA-p96f-8xj2-g85p', 'GHSA-qv2w-fc3h-pm27', 'GHSA-rgjp-p5j7-w36x',
            'GHSA-wpwg-r92p-fjjh', 'GHSA-xm6h-2993-3ch9',
        ],
    },
}
APPROVED_ADVISORY_COUNT = {'DR-TAR-01': 22}
# Pinned retirements: id -> retired_on. DR-TAR-01 retired 2026-12-12 at the verified Angular 22 remediation (CLI
# 22.3.1, no tar in chat-ui/package-lock.json; the gate reported RETIREMENT_READY). Removing an entry here is a
# reviewed code change that needs a recorded owner decision.
RETIRED = {'DR-TAR-01': '2026-12-12'}
ENTRY_KEYS = {'id', 'approved', 'package', 'version', 'expires', 'expires_when_package_major_at_least',
              'dev_only', 'dependents', 'advisories'}
RETIRED_KEYS = {'id', 'retired_on', 'evidence'}


def advisory_id(source):
    url = source.get('url') or ''
    return url.rstrip('/').rsplit('/', 1)[-1] if url else str(source.get('source'))


def package_name(path):
    return path.rsplit('node_modules/', 1)[-1]


def dependents(lock, path):
    """Every declarer of the package at `path`: `key@version` for a lockfile package, `(root)#field` for the
    root manifest. Non-root packages: dependencies, optional and peer; the root also devDependencies (the root
    is the only manifest whose devDependencies are installed)."""
    name = package_name(path)
    found = []
    for key, meta in lock.get('packages', {}).items():
        if key == path:
            continue
        fields = ['dependencies', 'optionalDependencies', 'peerDependencies']
        if key == '':
            fields.append('devDependencies')
        for field in fields:
            if name in (meta.get(field) or {}):
                found.append(f'{ROOT}#{field}' if key == '' else f"{key}@{meta.get('version', '?')}")
    return sorted(set(found))


def installed(lock, name):
    return {key: meta.get('version') for key, meta in lock.get('packages', {}).items()
            if key == f'node_modules/{name}' or key.endswith(f'/node_modules/{name}')}


def governance_problems(doc, retired_pins=None):
    """Problems with the exceptions file itself: every active entry must equal its approved record, and no
    pinned-retired record may be active or missing from "retired" (retired_pins defaults to RETIRED)."""
    retired_pins = RETIRED if retired_pins is None else retired_pins
    problems = []
    active = doc.get('exceptions')
    retired = doc.get('retired', [])
    if not isinstance(active, list) or not isinstance(retired, list):
        return ['the exceptions file must have an "exceptions" list (and an optional "retired" list)']
    seen = set()
    for exc in active:
        eid = exc.get('id') if isinstance(exc, dict) else None
        if eid not in APPROVED:
            problems.append(f'exception {eid!r} is not an owner-approved record')
            continue
        if eid in retired_pins:
            problems.append(f'exception {eid} was retired on {retired_pins[eid]} and cannot be re-activated')
        if eid in seen:
            problems.append(f'exception {eid} is listed twice')
        seen.add(eid)
        if set(exc) != ENTRY_KEYS:
            problems.append(f'{eid}: fields {sorted(set(exc) ^ ENTRY_KEYS)} differ from the approved record')
            continue
        expected = APPROVED[eid]
        if len(exc['advisories']) != len(set(exc['advisories'])):
            problems.append(f'{eid}: an advisory id is listed twice')
        if sorted(set(exc['advisories'])) != sorted(expected['advisories']) \
                or len(set(exc['advisories'])) != APPROVED_ADVISORY_COUNT[eid]:
            problems.append(f'{eid}: the advisory ids differ from the {APPROVED_ADVISORY_COUNT[eid]} approved ids')
        for field in sorted(ENTRY_KEYS - {'advisories', 'dependents'}):
            if exc[field] != expected[field]:
                problems.append(f'{eid}: {field} {exc[field]!r} differs from the approved {expected[field]!r}')
        got = {k: sorted(v) for k, v in (exc['dependents'] or {}).items()} if isinstance(exc['dependents'], dict) else None
        if got != {k: sorted(v) for k, v in expected['dependents'].items()}:
            problems.append(f'{eid}: the dependency ancestry differs from the approved ancestry')
    for r in retired:
        rid = r.get('id') if isinstance(r, dict) else None
        if not isinstance(r, dict) or set(r) != RETIRED_KEYS or not str(r.get('evidence', '')).strip():
            problems.append(f'retired entry {rid!r} needs exactly id, retired_on and non-empty evidence')
            continue
        try:
            datetime.date.fromisoformat(r['retired_on'])
        except (TypeError, ValueError):
            problems.append(f'retired entry {rid}: retired_on is not a date')
        if rid in seen:
            problems.append(f'{rid} is both active and retired')
    listed = {r.get('id'): r.get('retired_on') for r in retired if isinstance(r, dict)}
    for rid, day in sorted(retired_pins.items()):
        if listed.get(rid) != day:
            problems.append(f'{rid} is retired (pinned {day}) and must stay listed under "retired" with that date')
    return problems


def exception_state(exc, lock, today):
    """(state, reasons) of an active entry against this lockfile and date; only ACTIVE waives."""
    if today > datetime.date.fromisoformat(exc['expires']):
        return 'EXPIRED', [f"{exc['id']} expired on {exc['expires']}"]
    limit = exc.get('expires_when_package_major_at_least')
    if limit:
        for key, version in installed(lock, limit['package']).items():
            major = (version or '').split('.')[0]
            if major.isdigit() and int(major) >= limit['major']:
                return 'ENDED', [f"{exc['id']} ended: {limit['package']} {version} reached major {limit['major']}"]
    problems = []
    copies = installed(lock, exc['package'])
    if copies != {f"node_modules/{exc['package']}": exc['version']}:
        problems.append(f"{exc['id']} covers exactly one {exc['package']}@{exc['version']}; the lockfile has {copies}")
    packages = lock.get('packages', {})
    root_prod = set((packages.get('', {}).get('dependencies') or {}))
    for path, expected in exc.get('dependents', {}).items():
        actual = dependents(lock, path)
        if actual != sorted(expected):
            problems.append(f"{exc['id']}: {path} is required by {actual}, approved only for {sorted(expected)}")
        if exc.get('dev_only'):
            meta = packages.get(path)
            if meta is None or meta.get('dev') is not True:
                problems.append(f"{exc['id']}: {path} is not a development-only package in the lockfile")
            if package_name(path) in root_prod:
                problems.append(f"{exc['id']}: {package_name(path)} is a production dependency of the root")
    return ('NOT_APPLICABLE', problems) if problems else ('ACTIVE', [])


def reported_findings(audit):
    """(package, advisory id, severity, advisory's own package name, range) for every direct advisory."""
    out = []
    for name, vuln in sorted(audit['vulnerabilities'].items()):
        for source in vuln.get('via', []):
            if isinstance(source, dict):
                out.append((name, advisory_id(source), (source.get('severity') or '').lower(),
                            source.get('name', name), vuln.get('range', '')))
    return out


def check(audit, lock, doc, today, retired_pins=None):
    """Returns (violations, waived, reported_moderate, status) for an audit report, lockfile, exceptions file.
    retired_pins defaults to the live RETIRED pins; the self-test passes {} only to replay the pre-retirement
    (2026-12-11) governance for the historical cases."""
    if not isinstance(audit, dict) or not isinstance(audit.get('vulnerabilities'), dict) or 'metadata' not in audit:
        return ['the npm audit report is missing or malformed (did `npm audit --json` reach the registry?)'], [], [], []
    governance = governance_problems(doc, retired_pins)
    violations = [f'exceptions file: {p}' for p in governance]
    active_entries = [e for e in doc.get('exceptions', []) if isinstance(e, dict) and e.get('id') in APPROVED]
    if governance:
        active_entries = []  # a file that differs from the approved records waives nothing
    findings = reported_findings(audit)
    states = {}
    for exc in active_entries:
        states[exc['id']] = exception_state(exc, lock, today)
    waived, moderate = [], []
    for name, gid, severity, own_name, rng in findings:
        entry = f'{gid} ({severity}) on {name} {rng}'.strip()
        covering = [e for e in active_entries if states[e['id']][0] == 'ACTIVE' and e['package'] == name
                    and own_name == name and gid in e['advisories']]
        listed = [e for e in active_entries if e['package'] == name and gid in e['advisories']]
        if covering:
            waived.append(f'{entry} [waived by {covering[0]["id"]}, expires {covering[0]["expires"]}]')
        elif severity in ENFORCED:
            why = '' if not listed else f' [not waived: {listed[0]["id"]} is {states[listed[0]["id"]][0]}]'
            violations.append(entry + why)
        else:
            moderate.append(entry)
    status = []
    for exc in active_entries:
        state, reasons = states[exc['id']]
        still_reported = sorted({gid for name, gid, _, _, _ in findings
                                 if name == exc['package'] and gid in exc['advisories']})
        if not still_reported:
            reasons = reasons + [f"none of the {len(exc['advisories'])} listed advisories is reported; "
                                 f"{exc['package']} copies in the lockfile: {installed(lock, exc['package'])}"]
            state = 'RETIREMENT_READY'
        status.append({'id': exc['id'], 'state': state, 'reasons': reasons,
                       'listed_advisories_reported': still_reported, 'expires': exc['expires'],
                       'checked_on': today.isoformat()})
    for r in doc.get('retired', []) if not governance else []:
        status.append({'id': r['id'], 'state': 'RETIRED', 'reasons': [r['evidence']], 'retired_on': r['retired_on'],
                       'checked_on': today.isoformat()})
    return violations, waived, moderate, status


def load_exceptions(path):
    with open(path, encoding='utf-8') as f:
        return json.load(f)


def run(audit_path, lock_path, exceptions_path, today, status_path=None):
    with open(audit_path, encoding='utf-8') as f:
        try:
            audit = json.load(f)
        except json.JSONDecodeError:
            audit = None
    with open(lock_path, encoding='utf-8') as f:
        lock = json.load(f)
    violations, waived, moderate, status = check(audit, lock, load_exceptions(exceptions_path), today)
    for w in waived:
        print(f'WAIVED   {w}')
    for m in moderate:
        print(f'REPORTED {m}')
    for s in status:
        print(f"STATUS   {s['id']}: {s['state']}" + (f" ({'; '.join(s['reasons'])})" if s['reasons'] else ''))
        if s['state'] == 'RETIREMENT_READY':
            print(f"RETIRE   {s['id']} is no longer needed: move it to \"retired\" in "
                  f"{os.path.basename(exceptions_path)} with retired_on and this evidence")
    for v in violations:
        print(f'FAIL     {v}')
    if status_path:
        with open(status_path, 'w', encoding='utf-8') as f:
            json.dump({'checked_on': today.isoformat(), 'violations': violations, 'waived': len(waived),
                       'moderate_or_lower': len(moderate), 'exceptions': status}, f, indent=2)
    print(f'npm advisory gate: {len(violations)} violation(s), {len(waived)} waived, '
          f'{len(moderate)} moderate or lower reported')
    return 1 if violations else 0


# ---------------------------------------------------------------------------------------------- self-test
def _lock(tar_version='7.5.24', cli='20.3.43', extra=None, without_tar=False, root_extra=None, undev=None):
    packages = {
        '': {'name': 'chat-ui', 'dependencies': {'@angular/core': '20.3.36'},
             'devDependencies': {'@angular/cli': cli}},
        'node_modules/@angular/core': {'version': '20.3.36'},
        'node_modules/@angular/cli': {'version': cli, 'dev': True, 'dependencies': {'pacote': '21.5.1'}},
        'node_modules/pacote': {'version': '21.5.1', 'dev': True,
                                'dependencies': {'tar': '^7.4.3', '@npmcli/run-script': '^10.0.0'}},
        'node_modules/@npmcli/run-script': {'version': '10.0.4', 'dev': True, 'dependencies': {'node-gyp': '^12.1.0'}},
        'node_modules/node-gyp': {'version': '12.4.0', 'dev': True, 'dependencies': {'tar': '^7.5.4'}},
        'node_modules/tar': {'version': tar_version, 'dev': True},
    }
    if without_tar:
        # The remediated shape: Angular CLI 22 has no pacote/node-gyp path to tar.
        for key in ('node_modules/tar', 'node_modules/pacote', 'node_modules/@npmcli/run-script',
                    'node_modules/node-gyp'):
            packages.pop(key)
        packages['node_modules/@angular/cli'].pop('dependencies')
    for field, deps in (root_extra or {}).items():
        packages[''].setdefault(field, {}).update(deps)
    for key in undev or []:
        packages[key].pop('dev', None)
    packages.update(extra or {})
    return {'lockfileVersion': 3, 'packages': packages}


def _audit(ids, extra=None, tar=True):
    vulns = {'glob': {'name': 'glob', 'severity': 'moderate', 'range': '<=14.0.5', 'effects': [],
                      'via': [{'source': 1, 'name': 'glob', 'url': 'https://github.com/advisories/GHSA-qxr8-q827-836c',
                               'severity': 'moderate'}]}}
    if tar:
        vulns['tar'] = {'name': 'tar', 'severity': 'high', 'isDirect': False, 'range': '<=8.0.1', 'effects': [],
                        'via': [{'source': i, 'name': 'tar', 'url': f'https://github.com/advisories/{i}',
                                 'severity': 'moderate' if i == 'GHSA-p96f-8xj2-g85p' else 'high'} for i in ids]}
    vulns.update(extra or {})
    return {'auditReportVersion': 2, 'vulnerabilities': vulns, 'metadata': {'vulnerabilities': {}}}


def self_test():
    live = load_exceptions(DEFAULT_EXCEPTIONS)
    assert not governance_problems(live), governance_problems(live)
    # The 40 historical cases (REV-G1-02/03) use the pinned approved record as their fixture, because the live
    # file no longer holds an active entry, and they replay the pre-retirement governance (no retirement pins).
    doc = {'exceptions': [copy.deepcopy(APPROVED['DR-TAR-01'])], 'retired': []}
    assert not governance_problems(doc, {}), governance_problems(doc, {})
    ids = APPROVED['DR-TAR-01']['advisories']
    assert len(ids) == 22 and len(set(ids)) == 22
    today = datetime.date(2026, 12, 11)
    new_high = {'source': 9, 'name': 'x', 'url': 'https://github.com/advisories/GHSA-zzzz-zzzz-zzzz', 'severity': 'high'}
    tar_vuln = _audit(ids)['vulnerabilities']['tar']

    def edited(**changes):
        d = copy.deepcopy(doc)
        for k, v in changes.items():
            if v is None:
                d['exceptions'][0].pop(k)
            else:
                d['exceptions'][0][k] = v
        return d

    retired_doc = {'exceptions': [], 'retired': [{'id': 'DR-TAR-01', 'retired_on': '2027-02-01',
                                                  'evidence': 'Angular CLI 22.x lockfile has no tar; npm audit clean'}]}
    # (name, audit, lock, exceptions doc, day, must pass, expected DR-TAR-01 state or None)
    cases = [
        ('approved DR-TAR-01 state passes', _audit(ids), _lock(), doc, today, True, 'ACTIVE'),
        ('the last day before expiry still passes', _audit(ids), _lock(), doc, datetime.date(2027, 3, 11), True,
         'ACTIVE'),
        ('a subset of the listed advisories still passes', _audit(ids[:5]), _lock(), doc, today, True, 'ACTIVE'),
        # -- new advisories (REV-G1-02)
        ('a new High advisory on another package fails',
         _audit(ids, {'vite': {'name': 'vite', 'severity': 'high', 'range': '<7', 'via': [dict(new_high, name='vite')]}}),
         _lock(), doc, today, False, 'ACTIVE'),
        ('a Critical advisory fails',
         _audit(ids, {'x': {'name': 'x', 'severity': 'critical', 'range': '*', 'via': [dict(new_high, severity='critical')]}}),
         _lock(), doc, today, False, 'ACTIVE'),
        ('an unlisted High advisory on tar fails',
         _audit(ids, {'tar': dict(tar_vuln, via=tar_vuln['via'] + [dict(new_high, name='tar')])}),
         _lock(), doc, today, False, 'ACTIVE'),
        ('a listed advisory on another package fails',
         _audit(ids, {'minipass': {'name': 'minipass', 'severity': 'high', 'range': '*',
                                   'via': [{'source': 2, 'name': 'minipass', 'severity': 'high',
                                            'url': 'https://github.com/advisories/GHSA-25mm-r35j-6hgm'}]}}),
         _lock(), doc, today, False, 'ACTIVE'),
        ('a listed advisory whose own package is not tar fails',
         _audit(ids, {'tar': dict(tar_vuln, via=[dict(tar_vuln['via'][0], name='minipass')])}),
         _lock(), doc, today, False, 'ACTIVE'),
        ('a malformed report fails', {'error': 'ENOTFOUND registry'}, _lock(), doc, today, False, None),
        # -- version, copies, ancestry, dev-only (REV-G1-02)
        ('another tar version fails', _audit(ids), _lock(tar_version='7.5.25'), doc, today, False, 'NOT_APPLICABLE'),
        ('a second tar copy fails', _audit(ids),
         _lock(extra={'node_modules/foo/node_modules/tar': {'version': '6.2.1', 'dev': True}}), doc, today, False,
         'NOT_APPLICABLE'),
        ('a third dependent of tar fails', _audit(ids),
         _lock(extra={'node_modules/cacache': {'version': '20.0.0', 'dev': True, 'dependencies': {'tar': '^7.0.0'}}}),
         doc, today, False, 'NOT_APPLICABLE'),
        ('a direct root devDependency on tar fails', _audit(ids), _lock(root_extra={'devDependencies': {'tar': '7.5.24'}}),
         doc, today, False, 'NOT_APPLICABLE'),
        ('a root production dependency on tar fails', _audit(ids), _lock(root_extra={'dependencies': {'tar': '7.5.24'}}),
         doc, today, False, 'NOT_APPLICABLE'),
        ('a root production dependency on pacote fails', _audit(ids),
         _lock(root_extra={'dependencies': {'pacote': '21.5.1'}}), doc, today, False, 'NOT_APPLICABLE'),
        ('another package requiring pacote fails', _audit(ids),
         _lock(extra={'node_modules/@schematics/x': {'version': '1.0.0', 'dev': True, 'dependencies': {'pacote': '*'}}}),
         doc, today, False, 'NOT_APPLICABLE'),
        ('another package requiring node-gyp fails', _audit(ids),
         _lock(extra={'node_modules/bcrypt': {'version': '5.1.1', 'dependencies': {'node-gyp': '*'}}}),
         doc, today, False, 'NOT_APPLICABLE'),
        ('another package requiring @npmcli/run-script fails', _audit(ids),
         _lock(extra={'node_modules/libnpmexec': {'version': '9.0.0', 'dev': True,
                                                  'dependencies': {'@npmcli/run-script': '*'}}}),
         doc, today, False, 'NOT_APPLICABLE'),
        ('@angular/cli as a root production dependency fails', _audit(ids),
         _lock(root_extra={'dependencies': {'@angular/cli': '20.3.43'}}), doc, today, False, 'NOT_APPLICABLE'),
        ('another @angular/cli version fails', _audit(ids), _lock(cli='20.3.44'), doc, today, False, 'NOT_APPLICABLE'),
        ('tar not marked development-only fails', _audit(ids), _lock(undev=['node_modules/tar']), doc, today, False,
         'NOT_APPLICABLE'),
        ('pacote not marked development-only fails', _audit(ids), _lock(undev=['node_modules/pacote']), doc, today,
         False, 'NOT_APPLICABLE'),
        # -- the exceptions file cannot broaden the approved record (REV-G1-02)
        ('a 23rd advisory id in the file fails', _audit(ids), _lock(),
         edited(advisories=ids + ['GHSA-zzzz-zzzz-zzzz']), today, False, None),
        ('a missing advisory id in the file fails', _audit(ids[1:]), _lock(), edited(advisories=ids[1:]), today, False,
         None),
        ('a duplicated advisory id in the file fails', _audit(ids), _lock(), edited(advisories=ids + ids[:1]), today,
         False, None),
        ('a later expiry in the file fails', _audit(ids), _lock(), edited(expires='2027-09-11'), today, False, None),
        ('another version in the file fails', _audit(ids), _lock(tar_version='7.5.25'), edited(version='7.5.25'),
         today, False, None),
        ('a widened ancestry in the file fails', _audit(ids),
         _lock(extra={'node_modules/cacache': {'version': '20.0.0', 'dev': True, 'dependencies': {'tar': '^7.0.0'}}}),
         edited(dependents=dict(APPROVED['DR-TAR-01']['dependents'], **{'node_modules/tar': [
             'node_modules/cacache@20.0.0', 'node_modules/node-gyp@12.4.0', 'node_modules/pacote@21.5.1']})),
         today, False, None),
        ('dropping the development-only condition fails', _audit(ids), _lock(), edited(dev_only=False), today, False,
         None),
        ('dropping the Angular 22 end condition fails', _audit(ids), _lock(), edited(expires_when_package_major_at_least=None),
         today, False, None),
        ('an unapproved exception id fails', _audit(ids), _lock(),
         {'exceptions': doc['exceptions'] + [dict(copy.deepcopy(doc['exceptions'][0]), id='DR-OTHER-01')]},
         today, False, None),
        # -- expiry (REV-G1-02) and retirement (REV-G1-03)
        ('the exception expires after 2027-03-11', _audit(ids), _lock(), doc, datetime.date(2027, 3, 12), False,
         'EXPIRED'),
        ('the exception ends at Angular CLI 22 while tar is still vulnerable', _audit(ids), _lock(cli='22.0.0'), doc,
         today, False, 'ENDED'),
        ('remediated graph (no tar, CLI 22) passes with the exception still listed', _audit(ids, tar=False),
         _lock(cli='22.0.0', without_tar=True), doc, today, True, 'RETIREMENT_READY'),
        ('remediated graph passes after expiry with the exception still listed', _audit(ids, tar=False),
         _lock(cli='22.0.0', without_tar=True), doc, datetime.date(2027, 6, 1), True, 'RETIREMENT_READY'),
        ('remediated tar version (no advisories) passes on CLI 20', _audit(ids, tar=False), _lock(tar_version='8.0.2'),
         doc, today, True, 'RETIREMENT_READY'),
        ('remediated graph passes with the exception retired', _audit(ids, tar=False),
         _lock(cli='22.0.0', without_tar=True), retired_doc, today, True, 'RETIRED'),
        ('a retired exception never waives the vulnerable graph', _audit(ids), _lock(), retired_doc, today, False,
         'RETIRED'),
        ('a retired entry without evidence fails', _audit(ids, tar=False), _lock(cli='22.0.0', without_tar=True),
         {'exceptions': [], 'retired': [{'id': 'DR-TAR-01', 'retired_on': '2027-02-01', 'evidence': ' '}]},
         today, False, None),
        ('an exception both active and retired fails', _audit(ids), _lock(),
         dict(copy.deepcopy(doc), retired=retired_doc['retired']), today, False, None),
    ]
    assert len(cases) == 40, len(cases)
    # Historical cases: replayed with no retirement pins (the governance in force when DR-TAR-01 was ACTIVE).
    cases = [c + ({}, None) for c in cases]

    # -- pinned retirement (M2 bounded Angular remediation, 2026-12-12); live pins and the live exceptions file.
    final = _lock(cli='22.3.1', without_tar=True)      # Angular CLI 22.3.1: no pacote, node-gyp or tar
    v21 = _lock(cli='21.2.33')                         # the Angular 21 transitional graph (tar 7.5.24 kept)
    high = sorted(i for i in ids if i != 'GHSA-p96f-8xj2-g85p')
    active = {'exceptions': [copy.deepcopy(APPROVED['DR-TAR-01'])], 'retired': []}
    cases += [
        ('retired: the final Angular 22 graph passes with the live file', _audit(ids, tar=False), final, live, today,
         True, 'RETIRED', RETIRED, 0),
        ('retired: the Angular 20 graph is not waived (21 High tar violations)', _audit(ids), _lock(), live, today,
         False, 'RETIRED', RETIRED, 21),
        ('retired: the Angular 21 transitional graph is not waived (21 High tar violations)', _audit(ids), v21, live,
         today, False, 'RETIRED', RETIRED, 21),
        ('retired: a new High advisory on the final graph still fails',
         _audit(ids, {'vite': {'name': 'vite', 'severity': 'high', 'range': '<7', 'via': [dict(new_high, name='vite')]}},
                tar=False), final, live, today, False, 'RETIRED', RETIRED, 1),
        ('re-activating the exact approved record (retired entry removed) fails and waives nothing', _audit(ids),
         _lock(), active, today, False, None, RETIRED, 2 + len(high)),
        ('re-activating the approved record next to the retired entry fails', _audit(ids), _lock(),
         dict(copy.deepcopy(active), retired=copy.deepcopy(live['retired'])), today, False, None, RETIRED, None),
        ('dropping the pinned retired entry fails', _audit(ids, tar=False), final, {'exceptions': [], 'retired': []},
         today, False, None, RETIRED, 1),
        ('another retired_on for the pinned record fails', _audit(ids, tar=False), final,
         {'exceptions': [], 'retired': [dict(live['retired'][0], retired_on='2026-12-13')]}, today, False, None,
         RETIRED, 1),
    ]
    failed = 0
    for name, audit, lock, exc_doc, day, should_pass, expected_state, pins, count in cases:
        violations, waived, _, status = check(copy.deepcopy(audit), lock, exc_doc, day, pins)
        state = next((s['state'] for s in status if s['id'] == 'DR-TAR-01'), None)
        ok = (not violations) == should_pass and (expected_state is None or state == expected_state) \
            and (count is None or len(violations) == count) and (pins is not RETIRED or not waived)
        failed += not ok
        print(f"{'ok  ' if ok else 'FAIL'} {name}" + ('' if ok else f': state={state} violations={violations}'))
    print(f'npm advisory gate self-test: {len(cases) - failed}/{len(cases)} cases behaved as required')
    return 1 if failed else 0


def main(argv):
    if argv[1:2] == ['--self-test']:
        return self_test()
    args, exceptions_path, status_path = [], DEFAULT_EXCEPTIONS, None
    today = datetime.datetime.now(datetime.timezone.utc).date()
    it = iter(argv[1:])
    for a in it:
        if a == '--exceptions':
            exceptions_path = next(it)
        elif a == '--today':
            today = datetime.date.fromisoformat(next(it))
        elif a == '--status-json':
            status_path = next(it)
        else:
            args.append(a)
    if len(args) != 2:
        print(__doc__)
        return 2
    return run(args[0], args[1], exceptions_path, today, status_path)


if __name__ == '__main__':
    sys.exit(main(sys.argv))
