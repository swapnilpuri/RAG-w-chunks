# Risk Register

> **Status:** M0 deliverable — PROPOSED, pending human review. Likelihood/Impact: H/M/L.

| ID | Risk | L | I | Trigger / indicator | Mitigation | Owner decision | Milestone |
|---|---|---|---|---|---|---|---|
| RSK-01 | Vector index change (halfvec expression index) alters recall or ranking vs exact search | M | H | Recall@10 of ANN vs exact < 0.95 on the eval set | Keep full-precision `vector(3072)` column; rerank top candidates exactly; measure ANN-vs-exact recall in M1.1 and M7 | HD-01 | M1.1, M7 |
| RSK-02 | Re-embedding required if dimension strategy changes (cost, time) | M | M | Choosing 1536/768 dims | Prefer halfvec index over re-embedding; if reducing dims, re-embed by KB with shadow index | HD-01 | M7 |
| RSK-03 | Landing the uncommitted working-tree changes conflicts with M1 edits | M | M | M1 branch based on `main` | Decide base (HD-07) before M1.1; fix BOMs as the first commit | HD-07 | M1.1 |
| RSK-04 | Paid-call costs during verification and evaluation | M | M | Budget overruns; unexpected calls on error paths (DEF-014) | Budget per run, dry-run mode, mocks in CI, explicit authorization | HD-16 | M1.3, M4 |
| RSK-05 | Gemini embeddings not unit-normalized → inner-product ranking ≠ cosine | L | H | Live norm check ≠ 1 ± 1e-3 | Normalize at write and query time or switch to cosine operator; verify with a bounded live call | HD-16 | M1.3 |
| RSK-06 | Spring AI milestone → GA upgrade breaks APIs | M | M | Compile errors after upgrade | Upgrade in M1.4 with tests in place first; isolate behind a provider interface (M2) | HD-08 | M1.4, M2 |
| RSK-07 | JDK drift (27 breaks Lombok) | H | M | Developer default JDK changes | Maven enforcer + toolchains; CI matrix on supported JDK | HD-02 | M1.1 |
| RSK-08 | Third-party documents in the public repo create licensing exposure | M | M | Repo is public | Remove or replace with project-owned samples | HD-03 | M1.4 |
| RSK-09 | Graph RAG infrastructure choice (Neo4j vs Apache AGE) locks in too early | M | M | Choosing before evaluation data exists | Defer to M10.1 with a spike; keep graph behind an interface | HD-17 | M10.1 |
| RSK-10 | LLM-judge metrics are uncalibrated and mislead promotion decisions | H | H | Judge-human agreement below target | Calibration set and agreement thresholds before judged metrics gate anything | — | M4.2 |
| RSK-11 | Scope of M0–M19 too large for a single maintainer | H | M | Milestones slipping | Sub-milestones, optional items marked COULD, conditional M15 | HD-15 | all |
| RSK-12 | Introducing auth breaks the existing UI and scripts | M | L | 401s after M1.4 | Dev profile with local key; UI change in the same milestone | HD-06 | M1.4 |
| RSK-13 | Evaluation dataset too small (12 questions) to detect differences | H | H | Wide confidence intervals | Synthetic generation (M5) + human-reviewed gold set; report CIs | — | M4, M5 |
| RSK-14 | Large-document memory limits (DOCX/XLSX materialised) | M | M | OOM on large files | Size limits now (M1.4); true streaming readers in M6.3 | — | M1.4, M6.3 |
| RSK-15 | Sensitive content in logs, traces or evaluation datasets | M | H | Content in log output | Content-free logging by default; redaction in traces; dataset classification | — | M1.4, M3.1 |
