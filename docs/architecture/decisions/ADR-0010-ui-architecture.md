# ADR-0010: Studio UI architecture

- **Status:** Proposed for detailed architecture approval at G2 (AC-M2-01). Wireframes v1.0 (WF-001..WF-028, 8 sidebar sections) are the accepted design reference (DR-UI-01). The Angular baseline is 22.3.3 (DR-NG-MIG, merged in PR #18).
- **Date:** 2026-12-12
- **Requirements:** roadmap M2 "UI architecture (feature modules, design system)"; WF-012, WF-014, WF-015, WF-023, WF-025, WF-026 (M3.1); WF-001, WF-028 (M3.2).

## Decision

1. **Shell.** One Angular application (`chat-ui`, kept for continuity) becomes the Studio shell. It has:
   - a sidebar with the **8 sections of the prototype**, in the prototype's order and with its screen numbering;
   - a breadcrumb header;
   - a scope (knowledge-base) selector;
   - a theme toggle.

   Screens not yet implemented are listed in the sidebar as disabled, labelled with their milestone. They are never shown with fixture data, so no prototype fixture is presented as a production feature.
2. **Routing.** Each screen is one lazily loaded standalone route, `/wf-0NN-<slug>`, using the prototype's direct-route convention. The existing chat stays at `/`, and `/wf-014-chat` is the same component. **WF-015 is a drawer** inside WF-014 and WF-012, as the register notes say, and it also has a direct route `/wf-015-evidence/:traceId`.
3. **State.** Angular signals in feature-local services. There is no global store library (no new dependency). HTTP goes through one `ApiClient`, which:
   - adds the `X-API-Key` header (when configured), `X-Correlation-Id` and a fresh W3C `traceparent` to every request (ADR-0006);
   - maps problem details to typed errors.
4. **Design system.** CSS custom properties copied from the prototype's tokens (colours, spacing, radius, typography; light and dark), in `src/styles/tokens.css`, with small presentational components: card, field, badge, data table, empty state, banner. No UI component library is added (no new dependency).
5. **Streaming.** `fetch` + `ReadableStream` parsing of `text/event-stream` (ADR-0004). `EventSource` cannot send headers or POST bodies.
6. **Accessibility and testing.**
   - Every screen must pass the existing axe gate with 0 critical violations. The E2E script gains one route per implemented screen.
   - Unit specs per component. Focus management for the drawer; `aria-live` for streamed text.
7. **Login (WF-001).** In this milestone the screen supports the API-key sign-in the backend accepts today: the key is stored in `sessionStorage` only, never `localStorage`. The OIDC Authorization Code + PKCE flow is added when DR-G2-HD11B approves the identity-provider targets. The screen states which method is active.

## Consequences

The existing chat flow is preserved (roadmap "existing functionality to preserve"). New screens only call real APIs.

## As implemented (M3.1/M3.2, G2 draft PR)

- **Shell.** `App` renders the 8 groups and 28 screens of `core/screens.ts` (the prototype's order, the register's milestones). Implemented: WF-001, 012, 014, 015, 023, 025, 026, 028; the other 20 are disabled entries with their milestone. A breadcrumb, the knowledge-base selector (from `GET /api/rag/v1/knowledge-bases`, the caller's readable set; the choice is sent as `knowledgeBaseIds`) and a theme toggle (`data-theme`, the prototype's light/dark tokens in `src/styles/tokens.css`). Each screen owns its `main` landmark and `h1`. The shell uses default (Eager) change detection like the original root: the preserved chat mutates plain fields, and an OnPush shell skipped it after an asynchronous reply (found by the E2E smoke).
- **Chat (WF-014).** The original component moved unchanged in behaviour to `features/chat/chat-page` (SA-M3-19), still at `/`. Additions: a strategy selector (default = the server default, so the v1 body is unchanged), opt-in streaming over `fetch` (`ApiClient.stream`), the sources and trace of each answer, and the WF-015 drawer (`role=dialog`, `aria-modal`, focus moved in, Escape closes, focus returned to the opener).
- **API client.** `core/api-client.ts` adds `X-Correlation-Id`, a fresh `traceparent` and `X-API-Key` (when configured or signed in) to every request, and maps problem details to `ApiError`.
- **Backend read endpoints added for the shell** (`StudioController`; OpenAPI documented; `StudioApiTest`, `StudioCatalogIT`, `ObservabilitySummaryTest`): `GET /strategies`, `GET /knowledge-bases`, `GET /registry` (WF-023, read-only) and `GET /observability/summary` (WF-026; ADMIN only; the ADR-0006 §5 in-app summary, percentiles read as histogram-bucket upper bounds). `StudioApiTest` also guards that every `/api/rag/v1` controller is covered by the problem-detail handler (the G2-F-03 class of defect).
- **CORS.** A second, narrower mapping for the Studio paths (see SECURITY_ARCHITECTURE TB1); the `/ask` mapping is unchanged and registered first.
- **Gates.** 36 unit specs. The E2E smoke opens each implemented screen by direct route, checks the streamed answer, the drawer focus and the side-by-side playground, and runs axe on each: 0 violations of any impact locally (gate: 0 critical).
- **Not in this PR.** WF-001 OIDC (DR-G2-HD11B); WF-026 dashboards and external traces (DR-G2-HD14); provider policy and budget editing on WF-028 (no API in M3: configuration only).
