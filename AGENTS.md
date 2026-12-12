# Agent instructions (AdvancedRAGStudio)

These rules apply to every automated coding agent that works in this repository. They summarise binding governance; the linked documents are authoritative.

## Read first

1. [docs/execution/EXECUTION_STATE.json](docs/execution/EXECUTION_STATE.json): the current wave, gate, branch and next eligible work.
2. [docs/execution/DECISION_REGISTER.md](docs/execution/DECISION_REGISTER.md): owner decisions. Never ask again for a decided item, and never treat a pending item as approved.
3. [docs/execution/MASTER_EXECUTION_PROMPT.md](docs/execution/MASTER_EXECUTION_PROMPT.md) and its overlays.
4. [docs/engineering/ENGINEERING_STANDARDS.md](docs/engineering/ENGINEERING_STANDARDS.md), [docs/engineering/TESTING_STANDARDS.md](docs/engineering/TESTING_STANDARDS.md), [docs/engineering/DEFINITION_OF_DONE.md](docs/engineering/DEFINITION_OF_DONE.md).
5. The ADRs in [docs/architecture/decisions](docs/architecture/decisions/).

## Hard rules

- **Never** merge a PR, push to `main`, force-push a protected branch, or change rulesets, workflow permissions or repository settings.
- **Never** access, mount, connect to, back up, restore, restart or otherwise touch the protected legacy database, container or volume (`pgvector-db`, `document-streaming-ingestion-service_postgres_data`). AC-M1.1-07 is OPEN_NOT_AUTHORIZED.
- **No paid or external model-provider calls.** Tests use deterministic doubles (HD-16). Local models only under the bounded DR-LOCAL-MODEL policy.
- **No new dependency** (Maven artifact or plugin, npm package, container image) without an owner-approved exact target.
- Never weaken, skip or delete a test, gate or security control to get a green build.
- `BLOG.md` and `document-streaming-ingestion-service/knowledgebase/` working-tree files of the owner stay local and are never committed.
- Keep status words honest: criteria that wait for an owner decision or external verification stay OPEN or PARTIAL.

## How to build and test

- Use a separate clone, not the owner's checkout.
- Java runs on JDK 21 only (Enforcer `[21,22)`). The offline unit lane runs in `maven:3.9.12-eclipse-temurin-21` with `--network none`.
- DB integration tests run only through `scripts/ci/run-db-integration-tests.sh` (disposable fixtures on an internal network).
- Frontend: `chat-ui`, Node 24.24.0, `npm ci --ignore-scripts`.
- CI is authoritative. The three required checks must be green on the exact head before any handoff.
