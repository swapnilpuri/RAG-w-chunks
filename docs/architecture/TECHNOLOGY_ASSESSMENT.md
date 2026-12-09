# Technology Assessment

> **Status:** M0 deliverable — PROPOSED, pending human review. "Keep / Upgrade / Replace / Add / Evaluate" are recommendations, not decisions.

## 1. Existing stack

| Technology | Version found | Assessment | Recommendation |
|---|---|---|---|
| Java | POM target 21; builds on 25; fails on 27 | Lombok/javac incompatibility on 27 | **Keep** 21 LTS or move to 25 LTS (HD-02); enforce with Maven enforcer + toolchains |
| Spring Boot | 3.5.6 | Current line; advisories in transitive Tomcat/Spring Web (SEC-004) | **Upgrade** within 3.5.x (HD-08) |
| Spring AI | 1.1.0-M3 (milestone) | Milestone API; 5 advisories across 3 modules | **Upgrade** to a GA release (HD-08) |
| Apache Camel | 4.2.0 | Old 4.x; `camel-support` advisories | **Upgrade** to current 4.x LTS |
| PDFBox | 3.0.0 | Works; loads full document | **Keep/upgrade patch**; page limits |
| Apache POI | 5.2.5 + stray `poi-ooxml-schemas` 4.1.2 | Advisory on poi-ooxml; conflicting artifact | **Upgrade** and remove stray artifact |
| OkHttp (custom Gemini client) | — | Duplicates Spring AI functionality; key in URL | **Replace** with a provider interface (M2) |
| PostgreSQL + pgvector | `ankane/pgvector:latest` (PG 15.4 / pgvector 0.5.1) | Deprecated image; no halfvec features needed for the fix | **Upgrade** to pinned `pgvector/pgvector:pg17` (pgvector ≥ 0.8; 1.0.0 verified) |
| Schema management | `init.sql` | No migrations | **Add** Flyway |
| Angular | 20.3.6 | `@angular/core` advisory; tests broken | **Upgrade** patch; fix tests |
| Gemini embedding | `gemini-embedding-001`, 3072 | High dimension → index limit | **Keep**; evaluate reduced dims in M7 |
| Gemini chat | `gemini-2.5-flash` | Not verified live | **Keep**, behind abstraction |
| GitHub Actions | 1 workflow | Partial | **Extend** |

## 2. Candidate additions

| Need | Candidates | Recommendation | Milestone / decision |
|---|---|---|---|
| Sparse retrieval | PostgreSQL FTS (`tsvector`, GIN, `ts_rank_cd`); ParadeDB `pg_search` (BM25); OpenSearch | Start with PostgreSQL FTS (no new infrastructure); evaluate BM25 extension if quality gap | M8, HD-10 |
| Reranking | Cross-encoder (local, e.g. via ONNX/DJL) ; provider rerank APIs; LLM rerank | Interface + one local cross-encoder + one LLM reranker for comparison | M9 |
| Graph store | Apache AGE (PostgreSQL extension); Neo4j | Spike both on one KB; prefer AGE if query needs are met (one DB to operate) | M10.1, HD-17 |
| Evaluation | Java implementation of deterministic metrics; Python (Ragas/DeepEval-style) for judged metrics | Deterministic in Java (CI-friendly); Python worker only for judged metrics if justified | M4, HD-09 |
| Tracing | OpenTelemetry + Langfuse / Jaeger / Grafana Tempo | OTEL instrumentation first; backend per HD-14 | M3.1, M17 |
| Identity | Spring Security API key; Keycloak (OIDC) | API key in M1.4, OIDC in M3.2 | HD-11 |
| Object storage | Local FS; MinIO / S3 | Local FS until file sizes or multi-node require more | HD-12 |
| Dependency scanning | OSV-Scanner, OWASP dependency-check, npm audit, Dependabot | OSV-Scanner + npm audit in CI | M1.4 |
| Secret scanning | gitleaks | Add to CI | M1.4 |

## 3. Constraints verified in M0

- pgvector index dimension limits: `vector` ≤ 2000 for HNSW/IVFFlat; `halfvec` ≤ 4000 (verified indirectly: halfvec(3072) HNSW succeeds on 1.0.0).
- `<#>` returns negative inner product; for unit vectors `-(a <#> b)` = cosine similarity (verified: self = −1 distance / 0 cosine distance).
- Lombok with JDK 27 fails at compile time.
