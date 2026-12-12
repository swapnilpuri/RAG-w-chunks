# Wireframes v1.0 verification (re-run 2026-12-11, after the package was supplied)

Package: `AdvancedRAGStudio-Wireframes-v1.0.zip`, sha256 `26c4f41fb2c62820e61cfd95d0eb5c0939f1d7bf934932bcb9143e8b4503de1f`. The zip has 42 entries, and its extracted copy in `AdvancedRAGStudio-Wireframes-v1.0/` is byte-identical (`diff -r`).

Contents: `index.html`, `assets/app.js`, `assets/style.css`, `docs/` (review guide, traceability.csv, verification.txt, verify_browser.py), and 30 screenshots (WF-001..028, dark home, mobile home).

The package self-reports PASS on 28 navigation checks and 17 behavioural checks. **That self-report was not relied on.** The checks below are independent: my own script `evidence-activation-2026-12-11/scripts/verify_wireframes.mjs` drove headless Chrome 158 over the DevTools protocol, with a temporary profile and a direct `file://` launch. Raw output: `evidence-activation-2026-12-11/wireframes/wf-browser.json`.

## Results

| Check | Result |
|---|---|
| 28 views reachable by direct hash route `index.html#WF-nnn` | ✅ 28/28. The hash is kept, and the rendered `h1` equals the register name for every view. |
| Sidebar navigation | ✅ 28 links on every view, in 8 groups, with the active item = the current view on all 28 |
| In-page cross-links (navigation references) | ✅ 28 distinct link targets across all views. Each one, followed, renders the matching view. Every view has Home (WF-002) and Administration (WF-028) footer links. 21 views also have contextual "next step" links, e.g. WF-014 → WF-015 → WF-025, WF-018 → WF-020 → WF-022 → WF-027. |
| Invalid route (`#WF-999`) | Falls back to Home Dashboard (WF-002). This is a documented design behaviour, not an error. |
| JavaScript exceptions / console errors | ✅ 0 / 0 across all 28 views and the link traversal |
| Network | ✅ 87 requests, all `file:`. 0 external. The static scan finds no `http(s)` URL, `fetch`, XHR, WebSocket, `eval` or dynamic import. |
| Package `docs/traceability.csv` vs register `docs/design/wireframes.json` | ✅ 28 rows. Names, dispositions and authoritative FR mappings are identical after expanding ranges (`..`) and wildcards (`*`). |
| Package supplemental mappings vs v0.4 `REQUIREMENT_WIREFRAME_TRACEABILITY.csv` | ✅ identical: 42 FR→WF pairs, none missing or extra |
| Milestone allocation | ✅ It comes from the register (the package carries no milestone column) and was already verified: each WF is allocated once at its register `first_milestone`. The earliest is M3.1 (WF-012, 014, 015, 023, 025, 026). |
| Screenshots | 28 per-view screenshots are present. They are supplementary only and were not compared pixel by pixel. |

## Divergences to record (not defects)

1. **Navigation grouping.** The prototype's sidebar uses 8 groups, while the register's `nav_group` has 10 values.
   - Most changes are renames or merges: Shell and Home → Home & Access; Knowledge → Knowledge Studio; Configuration and Operations → Models & Operations; WF-028 → Administration.
   - Three views move: **WF-012** (Experiment → Indexing & Retrieval), **WF-013** (Experiment → RAG Studio) and **WF-021** (Operations → Evaluation Studio).
   - The owner accepted v1.0 with this navigation, so the prototype is the design reference. Update the register `nav_group` together with the disposition update (ARTIFACT_RECONCILIATION.md §3.6) at the first authorized docs update.
2. **Register dispositions.** WF-006, 007, 011, 019 and 022 are MERGE_CANDIDATE and WF-008 is OPTIONAL. The prototype implements all six as separate direct routes, consistent with the acceptance of all 28. The same register carry-forward applies.

## Limitations that remain (from the package's review guide, unchanged by this check)

- **Not verified:**
  - local-storage persistence after reload;
  - exhaustive interaction coverage;
  - accessibility conformance (axe or WCAG);
  - cross-browser behaviour (only Chrome headless was checked);
  - a full responsive audit (the mobile screenshot is illustrative).
- **Simulated behaviour:** fixture scores, lexical ranking, mock telemetry, non-streaming chat, a fixed graph projection, simplified versioning and audit.
- **Prototype only:** no production acceptance criterion is evidenced by the prototype, and none is closed.
- **One limitation closed:** the package's own tests could not launch the file directly (they injected the code into an in-memory page). This check **did** launch `index.html` directly over `file://`, so "direct launch" is now verified for navigation.

## Disposition

The B-WF-PKG limitation is **resolved**. Condition 7 of the earlier proposed authorization (no wireframe-dependent UI work until verification) is satisfied for navigation and identity. The wireframes remain a design reference, not acceptance evidence. Each UI milestone must still meet its own criteria, including AC-M1.4-05 (axe: 0 critical) for implemented screens.
