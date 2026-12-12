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
