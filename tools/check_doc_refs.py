#!/usr/bin/env python3
"""Documentation reference check (QUALITY_GATES, Hygiene job; DOC-002).

Every relative Markdown link in AGENTS.md, CLAUDE.md, docs/engineering and docs/architecture/decisions must resolve
to a file or directory inside the repository. External links (http, https, mailto) and pure in-page anchors are not
checked; a fragment after a path is ignored (only the path must exist). Links inside fenced code blocks and inline
code spans are not links and are skipped.

Usage:
  check_doc_refs.py [REPO_ROOT]     check the repository (default: the current directory)
  check_doc_refs.py --self-test     seeded fixture: one broken link must be reported, valid ones must not
Exit status: 0 when every reference resolves, 1 when any is broken, 2 on a usage error.
"""
import os
import re
import sys
import tempfile
from pathlib import Path
from urllib.parse import unquote

SCOPE_FILES = ("AGENTS.md", "CLAUDE.md")
SCOPE_DIRS = ("docs/engineering", "docs/architecture/decisions")

# [text](target) or [text](target "title"); images ![alt](src) too. Reference-style definitions: [id]: target
INLINE = re.compile(r"!?\[(?:[^\[\]]|\[[^\]]*\])*\]\(\s*<?([^)\s>]+)>?(?:\s+\"[^\"]*\")?\s*\)")
DEFINITION = re.compile(r"^\s{0,3}\[[^\]]+\]:\s*<?(\S+?)>?(?:\s+.*)?$")
FENCE = re.compile(r"^\s{0,3}(```|~~~)")
CODE_SPAN = re.compile(r"(`+)(?:(?!\1).)+?\1")
EXTERNAL = re.compile(r"^(?:[a-zA-Z][a-zA-Z0-9+.-]*:|//)")


def scope(root: Path):
    for name in SCOPE_FILES:
        if (root / name).is_file():
            yield root / name
    for d in SCOPE_DIRS:
        base = root / d
        if base.is_dir():
            yield from sorted(p for p in base.rglob("*.md") if p.is_file())


def links(text: str):
    """(line number, target) of every link outside code."""
    fenced = None
    for number, line in enumerate(text.splitlines(), start=1):
        m = FENCE.match(line)
        if m:
            if fenced is None:
                fenced = m.group(1)
            elif m.group(1) == fenced:
                fenced = None
            continue
        if fenced is not None:
            continue
        stripped = CODE_SPAN.sub("", line)
        d = DEFINITION.match(stripped)
        if d:
            yield number, d.group(1)
            continue
        for m in INLINE.finditer(stripped):
            yield number, m.group(1)


def broken(root: Path):
    root = root.resolve()
    problems = []
    checked = 0
    for path in scope(root):
        text = path.read_text(encoding="utf-8")
        for number, target in links(text):
            if EXTERNAL.match(target) or target.startswith("#"):
                continue
            checked += 1
            plain = re.split(r"[#?]", target, maxsplit=1)[0]
            plain = unquote(plain)
            resolved = (root / plain.lstrip("/")) if plain.startswith("/") else (path.parent / plain)
            resolved = Path(os.path.normpath(resolved))
            rel = path.relative_to(root).as_posix()
            if root != resolved and root not in resolved.parents:
                problems.append(f"{rel}:{number}: {target} leaves the repository")
            elif not resolved.exists():
                problems.append(f"{rel}:{number}: {target} does not exist")
    return checked, problems


def self_test() -> int:
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        (root / "docs/engineering").mkdir(parents=True)
        (root / "docs/architecture/decisions").mkdir(parents=True)
        (root / "docs/engineering/TARGET.md").write_text("# target\n", encoding="utf-8")
        (root / "AGENTS.md").write_text(
            "See [standards](docs/engineering/TARGET.md#section), [web](https://example.org/x),"
            " [anchor](#top) and [dir](docs/engineering/).\n"
            "```\n[in a fence](does/not/exist.md)\n```\n"
            "Inline code `[x](nope.md)` is not a link.\n"
            "[seeded](docs/engineering/MISSING.md)\n"
            "[ref]: ../outside.md\n", encoding="utf-8")
        (root / "docs/architecture/decisions/ADR-X.md").write_text(
            "[back](../../engineering/TARGET.md) [escaped](../../engineering/TARGET%2Emd)\n", encoding="utf-8")
        checked, problems = broken(root)
        expected = ["AGENTS.md:6: docs/engineering/MISSING.md does not exist",
                    "AGENTS.md:7: ../outside.md leaves the repository"]
        ok = problems == expected and checked == 6
        print(f"doc-refs self-test: {'PASS' if ok else 'FAIL'} (checked {checked}, reported {problems})")
        return 0 if ok else 1


def main(argv) -> int:
    if len(argv) > 2:
        print(__doc__, file=sys.stderr)
        return 2
    if len(argv) == 2 and argv[1] == "--self-test":
        return self_test()
    root = Path(argv[1]) if len(argv) == 2 else Path(".")
    if not (root / "docs").is_dir():
        print(f"doc-refs: {root} is not the repository root", file=sys.stderr)
        return 2
    checked, problems = broken(root)
    for p in problems:
        print(f"BROKEN {p}")
    print(f"doc-refs: {checked} relative reference(s) checked, {len(problems)} broken")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
