# Negative dataset fixtures (DEF-020, REV-B2B-08)

Malformed synthetic dataset records. `scripts/ci/check-datasets.py --self-test` substitutes each file for
the real dataset file of its kind (`questions/` for `questions.jsonl`, `expected-sources/` for
`expected-sources.json`, `eval-config/` for `eval-config.json`) and requires validation to fail with the
message listed for it in `expectations.json`. A fixture without an expectation fails the self-test.
Two further cases (a byte-order mark and invalid UTF-8) are generated at run time, because the repository
BOM check rejects committed BOMs.

These files are test data only. They are never ingested or evaluated.
