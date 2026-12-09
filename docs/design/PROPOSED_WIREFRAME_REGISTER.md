# Proposed Wireframe Register

> **Status:** M0 deliverable — PROPOSED, pending human review. Generated from the M0 register data; edit the JSON/CSV source registers and regenerate rather than editing tables by hand.
> **Baseline:** branch `cleanup/blog-prep` @ `cc3a174` + uncommitted working tree (see BUILD_AND_TEST_BASELINE.md).

Assessment of the proposed AdvancedRAGStudio screens. **REQUIRED** (needed by its first milestone), **REQUIRED_LATER**, **MERGE_CANDIDATE** (recommend folding into another screen), **OPTIONAL**. No wireframes or Angular screens were produced in M0; interactive HTML/CSS/JS wireframes are reviewed separately before each implementing milestone.

| ID | Screen | Assessment | Navigation group | Depends on | Requirements | First milestone | Notes |
|---|---|---|---|---|---|---|---|
| WF-001 | Login & Registration | REQUIRED | Shell | — | FR-ADM-001 | M3.2 | Registration may be disabled (IdP-managed); keep login only for single-org deployments. |
| WF-002 | Home Dashboard | REQUIRED_LATER | Home | WF-026, WF-021 | FR-OBS-001, FR-CE-014 | M4.1 | Start as a simple landing page linking to Chat and Evaluation; grow with metrics. |
| WF-003 | Knowledge Bases | REQUIRED | Knowledge | WF-001 | FR-KB-001, FR-KB-002, FR-KB-009, FR-KB-019 | M6.1 | Includes KB permissions tab (avoids a separate ACL screen). |
| WF-004 | Ingestion Studio | REQUIRED | Knowledge | WF-003 | FR-KB-003, FR-KB-016, FR-KB-017, FR-KB-020 | M6.1 | Upload + job monitor; folder-ingestion status visible here. |
| WF-005 | Document Explorer | REQUIRED | Knowledge | WF-003 | FR-KB-012..015, FR-KB-018, FR-CHK-012 | M6.1 | Versions, lineage, chunk view; overlaps with WF-006 for chunk inspection. |
| WF-006 | Chunking Studio | MERGE_CANDIDATE | Knowledge | WF-005 | FR-CHK-001..012 | M6.2 | Could be a tab of WF-005 (chunk preview/compare) plus profile editor. |
| WF-007 | Embedding Studio | MERGE_CANDIDATE | Indexing | WF-024 | FR-EMB-001..011 | M7 | Profiles and comparisons; candidate to merge with WF-024 (Training & Index Management). |
| WF-008 | Vector Explorer | OPTIONAL | Indexing | WF-007 | FR-EMB-013 | M7 | Diagnostic/learning value; low priority for production. |
| WF-009 | Knowledge Graph Explorer | REQUIRED_LATER | Graph | WF-010 | FR-KG-014, FR-RET-010..014 | M10.1 | Graph visualization with provenance drill-down. |
| WF-010 | Graph Construction Studio | REQUIRED_LATER | Graph | WF-011 | FR-KG-001..004, FR-KG-007 | M10.1 | Build jobs, extraction review. |
| WF-011 | Ontology Management | MERGE_CANDIDATE | Graph | — | FR-KG-005, FR-KG-006, FR-KG-008 | M10.2 | Could be a tab of WF-010. |
| WF-012 | Retrieval Playground | REQUIRED | Experiment | WF-015 | FR-RET-020, FR-RET-003..009, FR-QRY-* | M3.1 | Run a query against ≥ 1 strategy without generation; side-by-side lists. |
| WF-013 | Pipeline Designer | REQUIRED_LATER | Experiment | WF-012, WF-023 | FR-CHAT-007, FR-CHAT-008 | M13 | Read-only pipeline viewer earlier (M9); editor in M13. |
| WF-014 | RAG Chat Studio | REQUIRED | Chat | Existing chat UI | FR-CHAT-001..006, FR-CHAT-012, FR-CHAT-014..016 | M3.1 | Evolves the existing Angular chat (preserve); adds strategy selector, sources, streaming. |
| WF-015 | Retrieval & Evidence Inspector | REQUIRED | Chat | WF-014, WF-025 | FR-CHAT-002..004 | M3.1 | Panel/drawer within WF-014 and WF-012 rather than a standalone page. |
| WF-016 | Synthetic Dataset Generator | REQUIRED | Evaluation | WF-017 | FR-SYN-002..006 | M5 | — |
| WF-017 | Golden Dataset Studio | REQUIRED | Evaluation | — | FR-SYN-007..014, FR-GEVAL-006 | M5 | Includes annotation and holdout controls. |
| WF-018 | Evaluation Studio | REQUIRED | Evaluation | WF-017 | FR-REVAL-*, FR-GEVAL-*, FR-EXP-001..003 | M4.1 | Runs, metrics, CIs. |
| WF-019 | Graph Evaluation Studio | MERGE_CANDIDATE | Evaluation | WF-018 | FR-GREVAL-* | M11 | Likely a mode of WF-018 with graph-specific views. |
| WF-020 | Experiment Comparison | REQUIRED | Evaluation | WF-018 | FR-EXP-002..016, FR-CHAT-010 | M4.1 | Baseline vs candidate; trade-off charts. |
| WF-021 | Regression Dashboard | REQUIRED_LATER | Operations | WF-018, WF-020 | FR-CE-002..014 | M16 | Basic gate status visible in WF-018 from M4.1. |
| WF-022 | Failure Analysis Studio | MERGE_CANDIDATE | Evaluation | WF-018 | FR-EXP-014, FR-CE-010 | M4.2 | Could be a drill-down of WF-018/WF-020. |
| WF-023 | Model & Prompt Registry | REQUIRED | Configuration | — | FR-MDL-008..011, FR-MDL-016 | M3.1 | Read-only list in M3.1; management in M15. |
| WF-024 | Training & Index Management | REQUIRED_LATER | Configuration | WF-007, WF-023 | FR-EMB-008..010, FR-MDL-015, FR-MDL-016 | M7 | Index builds, re-embedding, promotion. |
| WF-025 | Trace Explorer | REQUIRED | Operations | — | FR-OBS-011, FR-OBS-013, FR-CHAT-009 | M3.1 | May be delegated to Grafana Tempo/Langfuse UI initially (HD-14). |
| WF-026 | Observability Dashboard | REQUIRED | Operations | — | FR-OBS-001..010 | M3.1 | Grafana dashboards first; embedded summary later. |
| WF-027 | Feedback & Improvement | REQUIRED_LATER | Operations | WF-014, WF-022 | FR-CE-016, FR-CE-017 | M17 | Thumbs/comments in WF-014 from M3.1 can feed it. |
| WF-028 | Administration | REQUIRED | Shell | WF-001 | FR-ADM-002..004, FR-MDL-013, FR-MDL-014 | M3.2 | Users/roles, providers, budgets, audit. |

Counts: MERGE_CANDIDATE 5, OPTIONAL 1, REQUIRED 15, REQUIRED_LATER 7.

## Proposed navigation hierarchy

| Group | Screens |
|---|---|
| Chat | WF-014 (with WF-015 panel) |
| Knowledge | WF-003 → WF-004, WF-005 (tabs: Chunks [WF-006]) |
| Indexing | WF-024 (tabs: Embedding profiles [WF-007], Vector Explorer [WF-008]) |
| Graph | WF-009, WF-010 (tab: Ontology [WF-011]) |
| Experiment | WF-012, WF-013 |
| Evaluation | WF-018 (modes: graph [WF-019]; drill-down: failures [WF-022]), WF-020, WF-016, WF-017 |
| Operations | WF-026, WF-025, WF-021, WF-027 |
| Configuration | WF-023 |
| Shell | WF-001, WF-002 (home), WF-028 (admin) |
