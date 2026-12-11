#!/usr/bin/env python3
"""Synthetic dataset validation (DEF-020, REV-B2B-08). Standard library only.

Validates the JSON and JSONL datasets in synthetic-data/evaluation against the JSON Schemas in
synthetic-data/schemas (the single source of truth for the record structure), plus the cross-record rules
a schema cannot express:

  * every file is strict UTF-8 without a byte-order mark; JSON is strict (no duplicate keys, no NaN or
    Infinity, no trailing data); every JSONL line is one JSON object (no blank lines);
  * question ids are unique;
  * every expected source exists in synthetic-data/documents;
  * an answerable question (should_answer = true) names at least one source and is not "out-of-scope";
    an unanswerable one names none and is "out-of-scope";
  * the keys of expected-sources.json are exactly the documents in synthetic-data/documents.

The validator implements the subset of JSON Schema (draft 2020-12) the schemas use and REJECTS any other
keyword, so a schema can never be silently weakened by an unsupported keyword.

Usage:
  check-datasets.py [ROOT]              validate ROOT/synthetic-data (default ROOT: .)
  check-datasets.py --self-test [ROOT]  the real dataset must pass; every negative fixture in
                                        scripts/ci/dataset-fixtures must fail with its expected error
Exit status 0 on success, 1 on a validation failure.
"""
import json
import os
import re
import shutil
import sys
import tempfile

ANNOTATIONS = {"$schema", "$id", "title", "description"}
SUPPORTED = ANNOTATIONS | {
    "type", "required", "properties", "additionalProperties", "propertyNames", "minProperties", "items",
    "minItems", "uniqueItems", "enum", "const", "minLength", "maxLength", "pattern", "minimum", "maximum",
}
TYPES = {
    "object": lambda v: isinstance(v, dict),
    "array": lambda v: isinstance(v, list),
    "string": lambda v: isinstance(v, str),
    "boolean": lambda v: isinstance(v, bool),
    "integer": lambda v: isinstance(v, int) and not isinstance(v, bool),
    "number": lambda v: isinstance(v, (int, float)) and not isinstance(v, bool),
}


class DatasetError(Exception):
    pass


def _same(a, b):
    """JSON equality (true is not 1)."""
    return type(a) is type(b) and a == b if isinstance(a, bool) or isinstance(b, bool) else a == b


def validate(value, schema, path="$"):
    """Returns a list of error strings for value against schema."""
    unknown = set(schema) - SUPPORTED
    if unknown:
        raise DatasetError(f"schema at {path} uses unsupported keyword(s) {sorted(unknown)}")
    errors = []
    if "type" in schema and not TYPES[schema["type"]](value):
        return [f"{path}: expected {schema['type']}, got {type(value).__name__}"]
    if "const" in schema and not _same(value, schema["const"]):
        errors.append(f"{path}: must be {json.dumps(schema['const'])}")
    if "enum" in schema and not any(_same(value, e) for e in schema["enum"]):
        errors.append(f"{path}: {json.dumps(value)} is not one of {schema['enum']}")
    if isinstance(value, str):
        if "minLength" in schema and len(value) < schema["minLength"]:
            errors.append(f"{path}: shorter than {schema['minLength']}")
        if "maxLength" in schema and len(value) > schema["maxLength"]:
            errors.append(f"{path}: longer than {schema['maxLength']}")
        if "pattern" in schema and not re.search(schema["pattern"], value):
            errors.append(f"{path}: {json.dumps(value)} does not match {schema['pattern']}")
    if TYPES["number"](value):
        if "minimum" in schema and value < schema["minimum"]:
            errors.append(f"{path}: below {schema['minimum']}")
        if "maximum" in schema and value > schema["maximum"]:
            errors.append(f"{path}: above {schema['maximum']}")
    if isinstance(value, list):
        if "minItems" in schema and len(value) < schema["minItems"]:
            errors.append(f"{path}: fewer than {schema['minItems']} item(s)")
        if schema.get("uniqueItems"):
            seen = []
            for item in value:
                if any(_same(item, s) for s in seen):
                    errors.append(f"{path}: duplicate item {json.dumps(item)}")
                seen.append(item)
        if "items" in schema:
            for i, item in enumerate(value):
                errors += validate(item, schema["items"], f"{path}[{i}]")
    if isinstance(value, dict):
        for key in schema.get("required", []):
            if key not in value:
                errors.append(f"{path}: missing required property '{key}'")
        if "minProperties" in schema and len(value) < schema["minProperties"]:
            errors.append(f"{path}: fewer than {schema['minProperties']} propert(ies)")
        properties = schema.get("properties", {})
        for key, item in value.items():
            if "propertyNames" in schema:
                errors += validate(key, schema["propertyNames"], f"{path}.<name {key}>")
            if key in properties:
                errors += validate(item, properties[key], f"{path}.{key}")
            elif "additionalProperties" in schema:
                extra = schema["additionalProperties"]
                if extra is False:
                    errors.append(f"{path}: unexpected property '{key}'")
                elif isinstance(extra, dict):
                    errors += validate(item, extra, f"{path}.{key}")
    return errors


def _no_duplicates(pairs):
    keys = [k for k, _ in pairs]
    dupes = sorted({k for k in keys if keys.count(k) > 1})
    if dupes:
        raise DatasetError(f"duplicate key(s) {dupes}")
    return dict(pairs)


def _no_constant(name):
    raise DatasetError(f"non-standard JSON constant {name}")


def parse_json(text, where):
    try:
        return json.loads(text, object_pairs_hook=_no_duplicates, parse_constant=_no_constant)
    except DatasetError as e:
        raise DatasetError(f"{where}: {e}") from None
    except json.JSONDecodeError as e:
        raise DatasetError(f"{where}: invalid JSON ({e.msg} at line {e.lineno} column {e.colno})") from None


def read_text(path):
    data = open(path, "rb").read()
    if data.startswith(b"\xef\xbb\xbf"):
        raise DatasetError(f"{path}: starts with a UTF-8 byte-order mark")
    try:
        return data.decode("utf-8")
    except UnicodeDecodeError as e:
        raise DatasetError(f"{path}: not valid UTF-8 ({e.reason} at byte {e.start})") from None


def load_schema(root, name):
    path = os.path.join(root, "synthetic-data", "schemas", name)
    return parse_json(read_text(path), path)


def check(root):
    """Validates ROOT/synthetic-data; returns the list of errors (empty when valid)."""
    data = os.path.join(root, "synthetic-data")
    evaluation = os.path.join(data, "evaluation")
    documents_dir = os.path.join(data, "documents")
    errors = []
    documents = sorted(f for f in os.listdir(documents_dir) if f.endswith(".md"))
    if not documents:
        errors.append(f"{documents_dir}: no documents")

    question_schema = load_schema(root, "question.schema.json")
    questions_path = os.path.join(evaluation, "questions.jsonl")
    questions = []
    try:
        lines = read_text(questions_path).replace("\r\n", "\n").split("\n")
        if lines and lines[-1] == "":
            lines.pop()
        if not lines:
            errors.append(f"{questions_path}: no questions")
        for number, line in enumerate(lines, 1):
            where = f"{questions_path}:{number}"
            if not line.strip():
                errors.append(f"{where}: blank line")
                continue
            try:
                record = parse_json(line, where)
            except DatasetError as e:
                errors.append(str(e))
                continue
            record_errors = validate(record, question_schema, f"{where}")
            errors += record_errors
            if not record_errors:
                questions.append((where, record))
    except DatasetError as e:
        errors.append(str(e))

    ids = {}
    for where, q in questions:
        if q["id"] in ids:
            errors.append(f"{where}: duplicate id '{q['id']}' (first at {ids[q['id']]})")
        ids.setdefault(q["id"], where)
        for source in q["expected_sources"]:
            if source not in documents:
                errors.append(f"{where}: expected source '{source}' is not a document in synthetic-data/documents")
        if q["should_answer"]:
            if not q["expected_sources"]:
                errors.append(f"{where}: an answerable question must name at least one expected source")
            if q["category"] == "out-of-scope":
                errors.append(f"{where}: an answerable question cannot be out-of-scope")
        else:
            if q["expected_sources"]:
                errors.append(f"{where}: an unanswerable question must not name expected sources")
            if q["category"] != "out-of-scope":
                errors.append(f"{where}: an unanswerable question must have category out-of-scope")

    for name, schema_name in (("expected-sources.json", "expected-sources.schema.json"),
                              ("eval-config.json", "eval-config.schema.json")):
        path = os.path.join(evaluation, name)
        try:
            value = parse_json(read_text(path), path)
        except DatasetError as e:
            errors.append(str(e))
            continue
        file_errors = validate(value, load_schema(root, schema_name), path)
        errors += file_errors
        if name == "expected-sources.json" and not file_errors:
            missing = sorted(set(documents) - set(value))
            unknown = sorted(set(value) - set(documents))
            if missing:
                errors.append(f"{path}: no entry for document(s) {missing}")
            if unknown:
                errors.append(f"{path}: entry for unknown document(s) {unknown}")
    return errors


def run(root):
    errors = check(root)
    for e in errors:
        print(f"DATASET ERROR {e}")
    if errors:
        print(f"{len(errors)} dataset error(s)")
        return 1
    print("datasets valid: questions.jsonl, expected-sources.json, eval-config.json")
    return 0


def self_test(root):
    """The real dataset must pass; every negative fixture must fail with its expected message."""
    if check(root):
        print("SELF-TEST FAILED: the real dataset does not validate")
        return 1
    fixtures = os.path.join(root, "scripts", "ci", "dataset-fixtures")
    expectations = parse_json(read_text(os.path.join(fixtures, "expectations.json")), "expectations.json")
    targets = {"questions": "questions.jsonl", "expected-sources": "expected-sources.json", "eval-config": "eval-config.json"}
    cases = [(f, expect) for f, expect in sorted(expectations.items())]
    # Generated case: a BOM cannot be committed (the repository BOM check rejects it).
    failures = 0
    with tempfile.TemporaryDirectory() as tmp:
        def candidate(replace_name, content_bytes):
            work = os.path.join(tmp, "case")
            shutil.rmtree(work, ignore_errors=True)
            shutil.copytree(os.path.join(root, "synthetic-data"), os.path.join(work, "synthetic-data"))
            with open(os.path.join(work, "synthetic-data", "evaluation", replace_name), "wb") as out:
                out.write(content_bytes)
            return check(work)

        real_questions = open(os.path.join(root, "synthetic-data", "evaluation", "questions.jsonl"), "rb").read()
        generated = [("generated: questions.jsonl with a BOM", "questions.jsonl", b"\xef\xbb\xbf" + real_questions,
                      "byte-order mark"),
                     ("generated: questions.jsonl that is not UTF-8", "questions.jsonl", real_questions + b"\xff\n",
                      "not valid UTF-8")]
        for label, name, content, expect in generated:
            failures += _expect(label, candidate(name, content), expect)
        listed = set()
        for fixture, expect in cases:
            kind = fixture.split("/")[0]
            if kind not in targets:
                print(f"SELF-TEST FAILED: unknown fixture kind in {fixture}")
                failures += 1
                continue
            listed.add(fixture)
            content = open(os.path.join(fixtures, fixture), "rb").read()
            failures += _expect(fixture, candidate(targets[kind], content), expect)
        on_disk = {f"{k}/{f}" for k in targets if os.path.isdir(os.path.join(fixtures, k))
                   for f in os.listdir(os.path.join(fixtures, k))}
        for unlisted in sorted(on_disk - listed):
            print(f"SELF-TEST FAILED: fixture {unlisted} has no expectation in expectations.json")
            failures += 1
    total = len(cases) + 2
    if failures:
        print(f"SELF-TEST FAILED: {failures} of {total} negative case(s) not rejected as expected")
        return 1
    print(f"self-test passed: the real dataset validates and all {total} negative cases are rejected")
    return 0


def _expect(label, errors, expect):
    if not errors:
        print(f"SELF-TEST FAILED: {label} was accepted (expected an error containing '{expect}')")
        return 1
    if not any(expect in e for e in errors):
        print(f"SELF-TEST FAILED: {label} failed for another reason: {errors}")
        return 1
    print(f"rejected as expected: {label}: {next(e for e in errors if expect in e)}")
    return 0


def main(argv):
    args = [a for a in argv if a != "--self-test"]
    root = args[0] if args else "."
    try:
        return self_test(root) if "--self-test" in argv else run(root)
    except DatasetError as e:
        print(f"DATASET ERROR {e}")
        return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
