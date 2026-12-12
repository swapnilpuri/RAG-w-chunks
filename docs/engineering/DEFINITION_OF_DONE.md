# Definition of done

Status: M2 deliverable (AC-M2-02).

A work item is **done** only when every line applies or is explicitly marked not applicable, with a reason, in its milestone record.

1. **Traceability.** The requirement, acceptance criterion, finding and wireframe ids are named in the milestone record. Evidence is cited by test class or by an artefact path.
2. **Contract.** The OpenAPI document is updated, the contract tests pass, and the v1 compatibility tests are untouched.
3. **Tests.** The lanes required by [TESTING_STANDARDS.md](TESTING_STANDARDS.md) §3 are added and pass, with zero skipped tests.
4. **Security.** Authentication and authorization are declared for every new route (`x-rag-permission`), and a negative test exists for every refusal. There is no new logging of content or secrets. The threat model is updated if a trust boundary changed.
5. **Data.** Migrations follow [MIGRATION_CONVENTIONS.md](MIGRATION_CONVENTIONS.md), with a rollback script, conformance-check updates and a manifest checksum.
6. **Dependencies.** No unapproved artifact, image or package. The advisory gates are green.
7. **UI.** It matches the wireframe layout and its section of the 8-group navigation. It uses real APIs only, axe shows 0 critical violations, and keyboard paths work.
8. **Operability.** Metrics, trace steps and health effects are documented. Configuration keys are registered in `ConfigurationKeyGuard` and documented in the README.
9. **CI.** The three required checks are green on the exact head.
10. **Status honesty.** Criteria that depend on owner decisions, external verification or real data stay OPEN or PARTIAL, with the blocking decision named.
