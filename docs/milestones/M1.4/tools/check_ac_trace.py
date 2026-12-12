#!/usr/bin/env python3
"""G1 evidence check (REV-G1 §3): every test cited by AC_RECONCILIATION_M1.csv exists at this head.

For each record, the m1_4_evidence column is scanned for `Class.method` and `Class(n)` references. A class must
exist as `Class.java` under a module's src/test tree (some exist in both services by design); a cited method must
be declared in one of them; for `Class(n)` one of them must declare at least n test methods (@Test, @ParameterizedTest, @RepeatedTest). Script
references (`scripts/...`, `.github/...`, `chat-ui/...`) must exist as files. The CSV is read, never changed.

Usage: py -3 -I docs/milestones/M1.4/tools/check_ac_trace.py <repository root>   (exit 1 on any missing item)
"""
import csv
import os
import re
import sys

ROOT = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else '.')
CSV = os.path.join(ROOT, 'docs', 'milestones', 'M1.4', 'AC_RECONCILIATION_M1.csv')
TEST_ANN = re.compile(r'@(Test|ParameterizedTest|RepeatedTest)\b')


def index_tests():
    found = {}
    for module in ('database-migrations', 'demorag', 'document-streaming-ingestion-service'):
        for base in ('src/test/java', 'src/it/java'):
            top = os.path.join(ROOT, module, base)
            for dirpath, _, files in os.walk(top):
                for f in files:
                    if f.endswith('.java'):
                        found.setdefault(f[:-5], []).append(os.path.join(dirpath, f))
    return found


def main():
    sys.stdout.reconfigure(encoding='utf-8')
    tests = index_tests()
    problems, checked = [], 0
    with open(CSV, encoding='utf-8') as f:
        rows = list(csv.DictReader(f))
    for row in rows:
        evidence = row['m1_4_evidence']
        refs = set()
        for cls, rest in re.findall(r'\b([A-Z][A-Za-z0-9]*(?:Test|IT)[A-Za-z0-9]*)((?:\.[a-z][A-Za-z0-9]*|\(\d+\))?)', evidence):
            refs.add((cls, rest))
        # methods listed after a comma inherit the previous class: "Cls.a, b" -> Cls.b
        for cls, tail in re.findall(r'\b([A-Z][A-Za-z0-9]*(?:Test|IT)[A-Za-z0-9]*)\.([a-z][A-Za-z0-9]*(?:, *[a-z][A-Za-z0-9]*)*)', evidence):
            for m in re.split(r', *', tail):
                refs.add((cls, '.' + m))
        for path in re.findall(r'((?:scripts|\.github|chat-ui)/[A-Za-z0-9_./-]+\.[a-z]+)', evidence):
            checked += 1
            if not os.path.isfile(os.path.join(ROOT, path)):
                problems.append(f"{row['acceptance_id']}: file {path} missing")
        for cls, rest in sorted(refs):
            checked += 1
            files = tests.get(cls, [])
            if not files:
                problems.append(f"{row['acceptance_id']}: test class {cls} not found")
                continue
            sources = [open(p, encoding='utf-8').read() for p in files]
            if rest.startswith('.'):
                if not any(re.search(r'\b' + re.escape(rest[1:]) + r'\s*\(', src) for src in sources):
                    problems.append(f"{row['acceptance_id']}: {cls}{rest} not declared")
            elif rest.startswith('('):
                n = int(rest[1:-1])
                most = max(len(TEST_ANN.findall(src)) for src in sources)
                if most < n:
                    problems.append(f"{row['acceptance_id']}: {cls} has {most} tests, cited {n}")
    print(f'{len(rows)} records, {checked} references checked, {len(problems)} problem(s)')
    for p in problems:
        print('MISSING', p)
    return 1 if problems else 0


if __name__ == '__main__':
    sys.exit(main())
