# ADR-0008: Evaluation runtime and the baseline runner

- **Status:** Proposed for detailed architecture approval at G2 (AC-M2-01). It implements HD-09 (Java only for deterministic metrics; direction approved) and HD-16 (mocked or synthetic provider verification only).
- **Date:** 2026-12-12
- **Requirements / findings:** TEST-005, FR-REVAL-007, FR-GEVAL-004, FR-RET-003, AC-M3.1-01, AC-M3.1-06, NFR-REPRO-001. Decision gate DR-BL-0.

## Decision

1. **Java only.** The runner is a `demorag` component, `BaselineRunner`, which calls `StrategyExecutor` in retrieval-only mode (ADR-0005). No Python worker is introduced (HD-09). The decision is revisited at M4.2 only if a judge library requires Python.
2. **Zero paid calls (FR-REVAL-007, AC-M3.1-01).**
   - Query embeddings come from a **recorded embedding source**, a versioned file of query vectors keyed by the query text's SHA-256. In CI they come from a **deterministic synthetic embedder** registered as its own embedding profile (`embedding:synthetic-hash-3072:…`).
   - The synthetic embedder is a seeded feature-hashing projection with no model, and it is labelled as synthetic everywhere it appears.
   - The runner refuses to start if the active embedding profile resolves to a cloud provider while `rag.provider.cloud-enabled=false`. It counts provider calls and fails if the count is not zero.
3. **Dataset.**
   - The baseline runs on the existing synthetic dataset v1 (`synthetic-data/`, validated by `check-datasets.py`).
   - Relevance is **document level** (roadmap M3.1 evaluation requirement).
   - Answerable and unanswerable questions are both included.
   - The dataset file's SHA-256, the strategy config ids, the embedding profile id and the corpus fingerprint are recorded in the report (AC-M3.1-06).
4. **Metrics.**
   - Retrieval: Recall@k, Precision@k, MRR, nDCG@k and Hit@k per strategy, with **95% bootstrap confidence intervals**, seeded, 1,000 resamples.
   - **Abstention accuracy** (FR-GEVAL-004) is computed deterministically from the response status: `NO_EVIDENCE` on unanswerable questions, or an answer on answerable ones. It covers precision, recall and accuracy.
   - Retrieval latency p50/p95/p99, reported but not gated.
   - `BaselineMetric` is the SPI (NFR-EXT-001).
5. **Reproducibility (AC-M3.1-06).** A re-run with the same pinned inputs must reproduce every deterministic retrieval metric exactly, and a test asserts byte equality of the metric section.
   - Generation baselines need generation calls. Under HD-16 they run only against the deterministic generation double, or under the bounded local-model authorization (DR-LOCAL-MODEL). The **documented tolerance for generation metrics** is part of the Baseline-0 proposal.
6. **Baseline-0 (DR-BL-0).** The runner produces `docs/milestones/M3.1/BASELINE-0.md` (measured numbers and their inputs). **The numbers are proposed, not accepted.** The owner approves them, the thresholds and the golden/holdout sets at G2 or G4 (DR-BL-0). FR-CHAT-012 (faithfulness above the approved threshold) stays OPEN until a threshold exists.
   - *As implemented (M3.1, retrieval only):*
     - **Runner.** `BaselineRunner` runs each strategy through `StrategyExecutor.retrieve` in retrieval-only mode, so no generation call is made. Its metrics are the `BaselineMetric` beans of `StandardMetrics` (k = 5), and each strategy is reported under its version for the run's embedding profile.
     - **Abstention.** Abstention is NO_EVIDENCE, meaning empty retrieval evidence; the generation-side status is not used.
     - **Refusal.** The runner refuses a non-synthetic, non-recorded profile while `rag.provider.cloud-enabled=false`. `BaselineRunnerRefusalTest` covers this.
     - **Driver and query embeddings.** The driver is the DB IT `BaselineRunnerIT`. It loads `synthetic-data`, chunks it with a fixed 1000/200 fixture chunker, registers the `SyntheticHashEmbedder` profile, and stamps that profile on every chunk. Query vectors reach the pipeline through the `EmbeddingService` seam, which the test binds to the same synthetic embedder.
     - **Provider calls.** The test asserts that the chat model is never touched.
     - **Reproducibility.** Two runs are byte-identical, and the committed `BASELINE-0.md` section must equal the generated one.
     - **Not implemented yet (carry-forward):**
       - the recorded embedding source (a query-vector file);
       - a standalone runner entry point outside the test lane;
       - a provider-call counter inside the runner;
       - generation baselines and their tolerance.
     - **Threshold calibration.** The production similarity threshold (0.3) is not calibrated for synthetic vectors, so most answerable questions abstain. A synthetic-profile threshold is an input to DR-BL-0.

## Consequences

- TEST-005 ("evaluation assets exist but nothing executes them") is addressed by a CI-executed runner.
- Synthetic-embedding numbers describe the *pipeline* on synthetic vectors, not semantic quality. Every report says so.
