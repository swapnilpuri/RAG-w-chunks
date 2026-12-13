# Engineering standards

Status: M2 deliverable (AC-M2-02). Approval is part of the consolidated G2 architecture approval. Applies to every change from G2 on.

Related:
- [TESTING_STANDARDS.md](TESTING_STANDARDS.md)
- [DEFINITION_OF_DONE.md](DEFINITION_OF_DONE.md)
- [MIGRATION_CONVENTIONS.md](MIGRATION_CONVENTIONS.md)
- [QUALITY_GATES.md](QUALITY_GATES.md)
- [SECURITY_ARCHITECTURE.md](SECURITY_ARCHITECTURE.md)
- [THREAT_MODEL.md](THREAT_MODEL.md)
- the ADRs under [../architecture/decisions](../architecture/decisions/)

## 1. Architecture rules

1. **Modular monolith** (ADR-0003). Reactor modules:
   - `database-migrations` is the only schema owner;
   - `rag-core` holds pure shared rules;
   - `demorag` is the query, registry, trace and admin API;
   - `document-streaming-ingestion-service` handles ingestion;
   - `chat-ui` is the Studio UI.

   Services never depend on each other. New deployables need an ADR.
2. **Dependencies.** Only owner-approved exact targets (HD-08a, HD-08b, DR-NG-MIG, later decisions). Adding an artifact, plugin, npm package or container image needs an approved exact target. The Enforcer rules and the npm and Maven advisory gates are never weakened.
3. **Schema.** Changes only through versioned migrations in `database-migrations` ([MIGRATION_CONVENTIONS.md](MIGRATION_CONVENTIONS.md)). The services never run Flyway (HD-04).
4. **One definition of each rule.** A rule that exists in `rag-core` (text normalisation, span validation, content-addressed ids, KB ids) is never re-implemented in a service.
5. **Extension through SPIs.** These are the SPIs:
   - `RetrievalStrategy`, registered with a configuration (ADR-0005);
   - `ProviderGateway` and its adapters;
   - `BaselineMetric` (ADR-0008).

   Orchestration code (`StrategyExecutor`, controllers, runner) does not change when an implementation is added (NFR-EXT-001).

## 2. Java (21)

- **Language and style.**
  - Records for immutable data.
  - Constructor injection, with no field injection.
  - `final` collaborators.
  - No static mutable state.
  - Lombok is only allowed where it is already used: `@Data` for configuration properties and `@Slf4j`.
- **Configuration.** `@ConfigurationProperties` with `@Validated` bounds. Every new key is listed in `ConfigurationKeyGuard`; unknown `rag.*` keys fail startup.
- **Errors.** Typed failures map to a `RagErrorCode` (HD-06). Provider and exception messages never reach responses. Logs contain codes and cause classes, and stacks only at DEBUG (SEC-003).
- **Transactions.**
  - No provider or network call inside a database transaction (ADR-0002).
  - Retrieval reads one REPEATABLE READ snapshot (REV-B1-04).
  - Writes run on the documented owner sessions.
- **SQL.**
  - Parameters only, never concatenated values. Constants built from `SchemaContract` are the only allowed string assembly.
  - Every retrieval statement carries the access-scope predicate (ADR-0007). Review rejects a retrieval statement without it.
- **Time.** Inject `Clock`, use UTC days, and keep windows monotonic (REV-G1-04).
- **Logging.**
  - SLF4J placeholders.
  - Never log query text, answers, chunk content, keys or tokens.
  - Every line carries `correlationId` and `traceId` from the MDC.

## 3. TypeScript / Angular (22.3.3)

- Standalone components, signals, `ChangeDetectionStrategy.OnPush` for new components, and lazily loaded routes per screen (ADR-0010).
- `strict` TypeScript and strict templates stay on. `any` only behind a typed adapter.
- All HTTP goes through `ApiClient`. There is no direct `fetch` except the SSE reader inside it.
- No secrets in the bundle. API keys are runtime input kept in `sessionStorage` (ADR-0010).
- Accessibility:
  - labels for every control;
  - `aria-live` for streamed or async text;
  - keyboard reachability;
  - focus return from drawers;
  - 0 critical axe violations.

## 4. SQL and migrations

See [MIGRATION_CONVENTIONS.md](MIGRATION_CONVENTIONS.md).

## 5. API contracts

See [ADR-0004](../architecture/decisions/ADR-0004-api-contract-conventions.md). OpenAPI first: the document and the controller change in the same commit, and `OpenApiContractTest` checks both directions.

## 6. Commits, branches and PRs

- One consolidated draft PR per delivery wave (G1/G2/G3/G5/G7). Coherent checkpoint commits with a "why" in the body.
- The agent never merges, force-pushes a protected branch, edits rulesets or workflow permissions, or changes repository settings.
- Every commit leaves the three required checks green, or the next commit fixes it before any handoff.

## 7. Documentation

- Each significant decision gets an ADR (NFR-MNT-002).
- Milestone evidence lives under `docs/milestones/<M>/`.
- Status words follow the register vocabulary (`OPEN`, `PARTIAL`, `SATISFIED`, `OPEN_NOT_AUTHORIZED`, ...). Never mark something accepted that the owner has not accepted.

## 8. Static analysis (NFR-MNT-001)

- Current gates:
  - `javac` with the project defaults;
  - the TypeScript strict compiler and Angular strict templates;
  - the advisory, secret, BOM and configuration gates.
- SpotBugs, ESLint and JaCoCo need new exact dependency targets. They are proposed in the G2 decision package (DR-G2-QA) and enforced once approved. Until then NFR-MNT-001 and NFR-TST-002 are **PARTIAL**.
