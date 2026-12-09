# UI Capability Inventory

> **Status:** M0 deliverable — PROPOSED, pending human review. Part 1 is the **EXISTING** UI as verified; Part 2 maps the 28 proposed wireframes to what exists today. Wireframe detail: [PROPOSED_WIREFRAME_REGISTER.md](PROPOSED_WIREFRAME_REGISTER.md).

## Part 1 — Existing UI (chat-ui, Angular 20.3.6)

| # | Element | Behaviour verified | Evidence | Issues |
|---|---|---|---|---|
| U1 | Single page, single route | Builds (299.34 kB initial); serves on dev server (preview http://127.0.0.1:4300 in M0, HTTP 200, title `ChatUi`) | ng-build.log, ng-serve.log | — |
| U2 | Message list (user/assistant) | Static: messages appended to an in-memory array; lost on reload | `app.ts` | No persistence (DEF-022) |
| U3 | Text input + send | Static: sends `POST {query}` | `services/chat.ts` | URL from `environment.apiUrl` (`http://localhost:8081`); prod environment file not wired via `fileReplacements` (DEF-022) |
| U4 | Loading indicator | Static | `app.html` | — |
| U5 | Error message | Static: generic message on HTTP error | `app.ts` | Cannot distinguish failure from "no information" because the backend masks errors (DEF-013) |
| U6 | Mode selection (basic/enhanced) | Absent — always basic | `chat.ts` sends `{query}` only | CAP-EX-030 |
| U7 | Sources / citations | Absent | — | Backend returns none (DEF-019) |
| U8 | Conversation context | Absent — each question independent | — | CAP-EX-031 |
| U9 | Accessibility | Not tested with tools; no `aria-live` region for new messages; `track message.timestamp` may collide (static review) | `app.html` | DEF-022 |
| U10 | Unit tests | 2/2 failing (NG0201 HttpClient provider; title text) | ng-test.log | TEST-001 |

Not verified in M0: end-to-end question/answer in the browser (requires the backend with live Gemini calls — HD-16 — and the CORS origin 4200).

## Part 2 — Proposed screens vs today

Assessment values: REQUIRED (needed by the roadmap), REQUIRED_LATER, MERGE_CANDIDATE (could be a tab/panel of another screen), OPTIONAL.

| WF | Screen | Assessment | Navigation | Exists today? | First milestone | Requirements |
|---|---|---|---|---|---|---|
| WF-001 | Login & Registration | REQUIRED | Shell | No | M3.2 | FR-ADM-001 |
| WF-002 | Home Dashboard | REQUIRED_LATER | Home | No | M4.1 | FR-OBS-001, FR-CE-014 |
| WF-003 | Knowledge Bases | REQUIRED | Knowledge | No | M6.1 | FR-KB-001, FR-KB-002, FR-KB-009, FR-KB-019 |
| WF-004 | Ingestion Studio | REQUIRED | Knowledge | No | M6.1 | FR-KB-003, FR-KB-016, FR-KB-017, FR-KB-020 |
| WF-005 | Document Explorer | REQUIRED | Knowledge | No | M6.1 | FR-KB-012..015, FR-KB-018, FR-CHK-012 |
| WF-006 | Chunking Studio | MERGE_CANDIDATE | Knowledge | No | M6.2 | FR-CHK-001..012 |
| WF-007 | Embedding Studio | MERGE_CANDIDATE | Indexing | No | M7 | FR-EMB-001..011 |
| WF-008 | Vector Explorer | OPTIONAL | Indexing | No | M7 | FR-EMB-013 |
| WF-009 | Knowledge Graph Explorer | REQUIRED_LATER | Graph | No | M10.1 | FR-KG-014, FR-RET-010..014 |
| WF-010 | Graph Construction Studio | REQUIRED_LATER | Graph | No | M10.1 | FR-KG-001..004, FR-KG-007 |
| WF-011 | Ontology Management | MERGE_CANDIDATE | Graph | No | M10.2 | FR-KG-005, FR-KG-006, FR-KG-008 |
| WF-012 | Retrieval Playground | REQUIRED | Experiment | No | M3.1 | FR-RET-020, FR-RET-003..009, FR-QRY-* |
| WF-013 | Pipeline Designer | REQUIRED_LATER | Experiment | No | M13 | FR-CHAT-007, FR-CHAT-008 |
| WF-014 | RAG Chat Studio | REQUIRED | Chat | Partially — existing chat screen | M3.1 | FR-CHAT-001..006, FR-CHAT-012, FR-CHAT-014..016 |
| WF-015 | Retrieval & Evidence Inspector | REQUIRED | Chat | No | M3.1 | FR-CHAT-002..004 |
| WF-016 | Synthetic Dataset Generator | REQUIRED | Evaluation | No | M5 | FR-SYN-002..006 |
| WF-017 | Golden Dataset Studio | REQUIRED | Evaluation | No | M5 | FR-SYN-007..014, FR-GEVAL-006 |
| WF-018 | Evaluation Studio | REQUIRED | Evaluation | No | M4.1 | FR-REVAL-*, FR-GEVAL-*, FR-EXP-001..003 |
| WF-019 | Graph Evaluation Studio | MERGE_CANDIDATE | Evaluation | No | M11 | FR-GREVAL-* |
| WF-020 | Experiment Comparison | REQUIRED | Evaluation | No | M4.1 | FR-EXP-002..016, FR-CHAT-010 |
| WF-021 | Regression Dashboard | REQUIRED_LATER | Operations | No | M16 | FR-CE-002..014 |
| WF-022 | Failure Analysis Studio | MERGE_CANDIDATE | Evaluation | No | M4.2 | FR-EXP-014, FR-CE-010 |
| WF-023 | Model & Prompt Registry | REQUIRED | Configuration | No | M3.1 | FR-MDL-008..011, FR-MDL-016 |
| WF-024 | Training & Index Management | REQUIRED_LATER | Configuration | No | M7 | FR-EMB-008..010, FR-MDL-015, FR-MDL-016 |
| WF-025 | Trace Explorer | REQUIRED | Operations | No | M3.1 | FR-OBS-011, FR-OBS-013, FR-CHAT-009 |
| WF-026 | Observability Dashboard | REQUIRED | Operations | No | M3.1 | FR-OBS-001..010 |
| WF-027 | Feedback & Improvement | REQUIRED_LATER | Operations | No | M17 | FR-CE-016, FR-CE-017 |
| WF-028 | Administration | REQUIRED | Shell | No | M3.2 | FR-ADM-002..004, FR-MDL-013, FR-MDL-014 |

## Part 3 — Preservation rules for the existing chat

1. Keep the current single-question flow working through M1 (backward-compatible `POST /api/rag/v1/ask {query}`; HD-06).
2. M1.4 fixes tests, moves the API URL into environment configuration and adds an accessible live region; it does **not** redesign the UI.
3. WF-014 (RAG Chat Studio) evolves this screen from M3.1: strategy selector, sources panel, outcome display (answered / abstained / failed).
