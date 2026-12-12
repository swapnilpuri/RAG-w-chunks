# Proposed Wireframe Register

> **Status:** M0 deliverable — PROPOSED, pending human review. Generated from the M0 register data; edit the JSON/CSV source registers and regenerate rather than editing tables by hand.
> **Baseline:** branch `cleanup/blog-prep` @ `cc3a174` + uncommitted working tree (see BUILD_AND_TEST_BASELINE.md).
> **Reconciled:** M1.4 first docs checkpoint (2026-12-11). `nav_group` now follows the owner-accepted v1.0 wireframe prototype (8 sidebar sections), and the five MERGE_CANDIDATE screens and the one OPTIONAL screen are reassessed because v1.0 implements all 28 as separate routes. Each changed row records its previous value in Notes. The new assessments of WF-006/007/008/011/019/022 follow the assessment of their group neighbours and were proposed for owner confirmation at G1 (see docs/milestones/M1.4/README.md). **Approved by the owner on 2026-12-11**, together with the eight navigation sections (docs/milestones/M1.4/POST_MERGE_REV-B2A-06.md §5).

Assessment of the proposed AdvancedRAGStudio screens. **REQUIRED** (needed by its first milestone), **REQUIRED_LATER**, **MERGE_CANDIDATE** (recommend folding into another screen), **OPTIONAL**. No wireframes or Angular screens were produced in M0. Interactive wireframes v1.0 (28 screens) were later accepted by the owner and are the design reference; prototype fixtures are not production data.

| ID | Screen | Assessment | Navigation group | Depends on | Requirements | First milestone | Notes |
|---|---|---|---|---|---|---|---|
| WF-001 | Login & Registration | REQUIRED | Home & Access | — | FR-ADM-001 | M3.2 | Registration may be disabled (IdP-managed); keep login only for single-org deployments. Reconciliation (M1.4 docs checkpoint): nav_group was Shell. |
| WF-002 | Home Dashboard | REQUIRED_LATER | Home & Access | WF-026, WF-021 | FR-OBS-001, FR-CE-014 | M4.1 | Start as a simple landing page linking to Chat and Evaluation; grow with metrics. Reconciliation (M1.4 docs checkpoint): nav_group was Home. |
| WF-003 | Knowledge Bases | REQUIRED | Knowledge Studio | WF-001 | FR-KB-001, FR-KB-002, FR-KB-009, FR-KB-019 | M6.1 | Includes KB permissions tab (avoids a separate ACL screen). Reconciliation (M1.4 docs checkpoint): nav_group was Knowledge. |
| WF-004 | Ingestion Studio | REQUIRED | Knowledge Studio | WF-003 | FR-KB-003, FR-KB-016, FR-KB-017, FR-KB-020 | M6.1 | Upload + job monitor; folder-ingestion status visible here. Reconciliation (M1.4 docs checkpoint): nav_group was Knowledge. |
| WF-005 | Document Explorer | REQUIRED | Knowledge Studio | WF-003 | FR-KB-012..015, FR-KB-018, FR-CHK-012 | M6.1 | Versions, lineage, chunk view; overlaps with WF-006 for chunk inspection. Reconciliation (M1.4 docs checkpoint): nav_group was Knowledge. |
| WF-006 | Chunking Studio | REQUIRED | Knowledge Studio | WF-005 | FR-CHK-001..012 | M6.2 | Could be a tab of WF-005 (chunk preview/compare) plus profile editor. Reconciliation (M1.4 docs checkpoint): nav_group was Knowledge; assessment was MERGE_CANDIDATE; v1.0 wireframes (owner-accepted) implement it as a separate route. |
| WF-007 | Embedding Studio | REQUIRED_LATER | Indexing & Retrieval | WF-024 | FR-EMB-001..011 | M7 | Profiles and comparisons; candidate to merge with WF-024 (Training & Index Management). Reconciliation (M1.4 docs checkpoint): nav_group was Indexing; assessment was MERGE_CANDIDATE; v1.0 wireframes (owner-accepted) implement it as a separate route. |
| WF-008 | Vector Explorer | REQUIRED_LATER | Indexing & Retrieval | WF-007 | FR-EMB-013 | M7 | Diagnostic/learning value; low priority for production. Reconciliation (M1.4 docs checkpoint): nav_group was Indexing; assessment was OPTIONAL; v1.0 wireframes (owner-accepted) implement it as a separate route. |
| WF-009 | Knowledge Graph Explorer | REQUIRED_LATER | Graph Studio | WF-010 | FR-KG-014, FR-RET-010..014 | M10.1 | Graph visualization with provenance drill-down. Reconciliation (M1.4 docs checkpoint): nav_group was Graph. |
| WF-010 | Graph Construction Studio | REQUIRED_LATER | Graph Studio | WF-011 | FR-KG-001..004, FR-KG-007 | M10.1 | Build jobs, extraction review. Reconciliation (M1.4 docs checkpoint): nav_group was Graph. |
| WF-011 | Ontology Management | REQUIRED_LATER | Graph Studio | — | FR-KG-005, FR-KG-006, FR-KG-008 | M10.2 | Could be a tab of WF-010. Reconciliation (M1.4 docs checkpoint): nav_group was Graph; assessment was MERGE_CANDIDATE; v1.0 wireframes (owner-accepted) implement it as a separate route. |
| WF-012 | Retrieval Playground | REQUIRED | Indexing & Retrieval | WF-015 | FR-RET-020, FR-RET-003..009, FR-QRY-* | M3.1 | Run a query against ≥ 1 strategy without generation; side-by-side lists. Reconciliation (M1.4 docs checkpoint): nav_group was Experiment. |
| WF-013 | Pipeline Designer | REQUIRED_LATER | RAG Studio | WF-012, WF-023 | FR-CHAT-007, FR-CHAT-008 | M13 | Read-only pipeline viewer earlier (M9); editor in M13. Reconciliation (M1.4 docs checkpoint): nav_group was Experiment. |
| WF-014 | RAG Chat Studio | REQUIRED | RAG Studio | Existing chat UI | FR-CHAT-001..006, FR-CHAT-012, FR-CHAT-014..016 | M3.1 | Evolves the existing Angular chat (preserve); adds strategy selector, sources, streaming. Reconciliation (M1.4 docs checkpoint): nav_group was Chat. |
| WF-015 | Retrieval & Evidence Inspector | REQUIRED | RAG Studio | WF-014, WF-025 | FR-CHAT-002..004 | M3.1 | Panel/drawer within WF-014 and WF-012 rather than a standalone page. Reconciliation (M1.4 docs checkpoint): nav_group was Chat. |
| WF-016 | Synthetic Dataset Generator | REQUIRED | Evaluation Studio | WF-017 | FR-SYN-002..006 | M5 | Reconciliation (M1.4 docs checkpoint): nav_group was Evaluation. |
| WF-017 | Golden Dataset Studio | REQUIRED | Evaluation Studio | — | FR-SYN-007..014, FR-GEVAL-006 | M5 | Includes annotation and holdout controls. Reconciliation (M1.4 docs checkpoint): nav_group was Evaluation. |
| WF-018 | Evaluation Studio | REQUIRED | Evaluation Studio | WF-017 | FR-REVAL-*, FR-GEVAL-*, FR-EXP-001..003 | M4.1 | Runs, metrics, CIs. Reconciliation (M1.4 docs checkpoint): nav_group was Evaluation. |
| WF-019 | Graph Evaluation Studio | REQUIRED_LATER | Evaluation Studio | WF-018 | FR-GREVAL-* | M11 | Likely a mode of WF-018 with graph-specific views. Reconciliation (M1.4 docs checkpoint): nav_group was Evaluation; assessment was MERGE_CANDIDATE; v1.0 wireframes (owner-accepted) implement it as a separate route. |
| WF-020 | Experiment Comparison | REQUIRED | Evaluation Studio | WF-018 | FR-EXP-002..016, FR-CHAT-010 | M4.1 | Baseline vs candidate; trade-off charts. Reconciliation (M1.4 docs checkpoint): nav_group was Evaluation. |
| WF-021 | Regression Dashboard | REQUIRED_LATER | Evaluation Studio | WF-018, WF-020 | FR-CE-002..014 | M16 | Basic gate status visible in WF-018 from M4.1. Reconciliation (M1.4 docs checkpoint): nav_group was Operations. |
| WF-022 | Failure Analysis Studio | REQUIRED | Evaluation Studio | WF-018 | FR-EXP-014, FR-CE-010 | M4.2 | Could be a drill-down of WF-018/WF-020. Reconciliation (M1.4 docs checkpoint): nav_group was Evaluation; assessment was MERGE_CANDIDATE; v1.0 wireframes (owner-accepted) implement it as a separate route. |
| WF-023 | Model & Prompt Registry | REQUIRED | Models & Operations | — | FR-MDL-008..011, FR-MDL-016 | M3.1 | Read-only list in M3.1; management in M15. Reconciliation (M1.4 docs checkpoint): nav_group was Configuration. |
| WF-024 | Training & Index Management | REQUIRED_LATER | Models & Operations | WF-007, WF-023 | FR-EMB-008..010, FR-MDL-015, FR-MDL-016 | M7 | Index builds, re-embedding, promotion. Reconciliation (M1.4 docs checkpoint): nav_group was Configuration. |
| WF-025 | Trace Explorer | REQUIRED | Models & Operations | — | FR-OBS-011, FR-OBS-013, FR-CHAT-009 | M3.1 | May be delegated to Grafana Tempo/Langfuse UI initially (HD-14). Reconciliation (M1.4 docs checkpoint): nav_group was Operations. |
| WF-026 | Observability Dashboard | REQUIRED | Models & Operations | — | FR-OBS-001..010 | M3.1 | Grafana dashboards first; embedded summary later. Reconciliation (M1.4 docs checkpoint): nav_group was Operations. |
| WF-027 | Feedback & Improvement | REQUIRED_LATER | Models & Operations | WF-014, WF-022 | FR-CE-016, FR-CE-017 | M17 | Thumbs/comments in WF-014 from M3.1 can feed it. Reconciliation (M1.4 docs checkpoint): nav_group was Operations. |
| WF-028 | Administration | REQUIRED | Administration | WF-001 | FR-ADM-002..004, FR-MDL-013, FR-MDL-014 | M3.2 | Users/roles, providers, budgets, audit. Reconciliation (M1.4 docs checkpoint): nav_group was Shell. |

Counts: REQUIRED 17, REQUIRED_LATER 11.

## Navigation hierarchy (v1.0 wireframe prototype)

| Group | Screens |
|---|---|
| Home & Access | WF-001, WF-002 |
| Knowledge Studio | WF-003, WF-004, WF-005, WF-006 |
| Indexing & Retrieval | WF-007, WF-008, WF-012 |
| Graph Studio | WF-009, WF-010, WF-011 |
| RAG Studio | WF-013, WF-014, WF-015 |
| Evaluation Studio | WF-016, WF-017, WF-018, WF-019, WF-020, WF-021, WF-022 |
| Models & Operations | WF-023, WF-024, WF-025, WF-026, WF-027 |
| Administration | WF-028 |

The M0 proposal (9 groups: Chat, Knowledge, Indexing, Graph, Experiment, Evaluation, Operations, Configuration, Shell, with WF-006/007/008/011/019/022 folded into other screens as tabs, modes or drill-downs) is superseded by the accepted v1.0 navigation. It remains in git history at `8ddadb7`.
