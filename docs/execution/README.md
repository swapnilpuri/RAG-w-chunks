# Execution control (docs/execution)

Persistent execution control for the AdvancedRAGStudio autonomous delivery programme, as required by the 2026-12-11 full-project activation authorization.

| File | Purpose |
|---|---|
| [MASTER_EXECUTION_PROMPT.md](MASTER_EXECUTION_PROMPT.md) | Governing execution prompt (approved governance) |
| [EXECUTION_MANIFEST.json](EXECUTION_MANIFEST.json) | Work packages, waves and gates |
| [EXECUTION_STATE.json](EXECUTION_STATE.json) | **Current** state (G1 conditionally closed; Wave 2 bounded Angular remediation in review) |
| [EXECUTION_STATE_v0.5_ACTIVATION.json](EXECUTION_STATE_v0.5_ACTIVATION.json) | State at activation, kept unchanged for history |
| [DECISION_REGISTER.md](DECISION_REGISTER.md) | Owner decisions (HD-*, DR-*) |
| [plans/](plans/) | Consolidated plans: M1.4 verification, dependency targets (HD-08b), tar remediation (DR-TAR-01), remaining gates, traceability, wireframe verification |
| [authorization/](authorization/) | Activation scope and review, and the owner's 2026-12-11 authorization text |

Milestone evidence lives under `docs/milestones/` (Wave 1: [docs/milestones/M1.4/README.md](../milestones/M1.4/README.md); Wave 2 bounded Angular remediation: [docs/milestones/M2/ANGULAR_REMEDIATION.md](../milestones/M2/ANGULAR_REMEDIATION.md)).

## Provenance

Copied from the owner-supplied activation package. Only line endings and byte-order marks were normalised, because the repository's hygiene gate forbids BOMs and the index stores LF. Two package files (`ARTIFACT_RECONCILIATION.md`, `READINESS_HANDOFF.md`) were not copied because they contain absolute local paths. Their carry-forward items are addressed in the M1.4 evidence record.

| Committed path | Source file | Source sha256 | Committed sha256 | Transformation |
|---|---|---|---|---|
| `MASTER_EXECUTION_PROMPT.md` | `MASTER_EXECUTION_PROMPT.md` | `9507001abe952ec20c99c31fa508e4b9724da9c6b4b6b547c4b0014855ce91da` | `9507001abe952ec20c99c31fa508e4b9724da9c6b4b6b547c4b0014855ce91da` | byte-identical |
| `EXECUTION_MANIFEST.json` | `EXECUTION_MANIFEST.json` | `39a20c8617c64d75db58931513931ba0672909a3fa30796c02347176430e67da` | `a6755e2bd71d5b0366266f1b87bb6c5f16f6b2ac7091e714216b07abde295386` | CRLF→LF |
| `EXECUTION_STATE_v0.5_ACTIVATION.json` | `EXECUTION_STATE.json` | `79c5067ab6f41bded342c6419361fc9dea1cb3d7c225cb03bdc46d269299c4e7` | `9b6e3e6bc313d2ab30561d5b0d9565386606833d03d0b0042f3cae83003134e8` | CRLF→LF |
| `DECISION_REGISTER.md` | `DECISION_REGISTER.md` | `cfa114863875ebef9d04a317f479cb9ea4b4e0eed0c33c3bbefc7fde8541d582` | `cfa114863875ebef9d04a317f479cb9ea4b4e0eed0c33c3bbefc7fde8541d582` | byte-identical |
| `plans/M1.4_VERIFICATION_PLAN.md` | `M1.4_VERIFICATION_PLAN.md` | `e93dd5e9ff15ae888ef58fa1fbd71a6f27a83020c8e25558f92e340ee7c1cee8` | `e93dd5e9ff15ae888ef58fa1fbd71a6f27a83020c8e25558f92e340ee7c1cee8` | byte-identical |
| `plans/DEPENDENCY_TARGET_MATRIX.md` | `DEPENDENCY_TARGET_MATRIX.md` | `54a44388da5b3c9ba4825075c4b850d550216f210a29071cbe41019b2d9f7a95` | `54a44388da5b3c9ba4825075c4b850d550216f210a29071cbe41019b2d9f7a95` | byte-identical |
| `plans/TAR_REMEDIATION_ASSESSMENT.md` | `TAR_REMEDIATION_ASSESSMENT.md` | `059052efa8227ddee759ed7eeaaf21237265b687c07ee351552fb13e8258123d` | `059052efa8227ddee759ed7eeaaf21237265b687c07ee351552fb13e8258123d` | byte-identical |
| `plans/DECISION_GATES_REMAINING.md` | `DECISION_GATES_REMAINING.md` | `120f96c2299f3bceec31d3f10dc98c652cca8ad584a3ed1d7ffb043228ecc4ef` | `120f96c2299f3bceec31d3f10dc98c652cca8ad584a3ed1d7ffb043228ecc4ef` | byte-identical |
| `plans/ACCEPTANCE_TRACEABILITY.csv` | `ACCEPTANCE_TRACEABILITY.csv` | `0de7b674999147502cb296606470d64dd1a3772a14a6e753db34d6f21f77cc44` | `ba5bc50dcee69f95d6cae53a90640511bea5d4268a114f9733027e8abad28873` | BOM removed, CRLF→LF |
| `plans/AC_EVIDENCE_RECONCILIATION_M1.csv` | `AC_EVIDENCE_RECONCILIATION_M1.csv` | `93f7da7fe7b6934384ce196ecbc3620b114901e2d71204946eebde9b481380ca` | `de968756d64f29db8bc7e59dd6e85467dc3efa68f354aa42db4ea510ea66a75b` | CRLF→LF |
| `plans/REQUIREMENT_WIREFRAME_TRACEABILITY.csv` | `REQUIREMENT_WIREFRAME_TRACEABILITY.csv` | `8051953e93b63417c04f97d7b29d5ea1a7db7b2645c223867fc07e4ca14ad17d` | `bb3a7d1ca259c70219b9907ec83931a43c73e81dc91cec318256853119327629` | BOM removed, CRLF→LF |
| `plans/WIREFRAME_VERIFICATION.md` | `WIREFRAME_VERIFICATION.md` | `837bc92ec156616eba81f59dd1c77e84e908496b2ee4349be07053fa20aa02f1` | `837bc92ec156616eba81f59dd1c77e84e908496b2ee4349be07053fa20aa02f1` | byte-identical |
| `authorization/ACTIVATION_AUTHORIZATION_SCOPE.md` | `ACTIVATION_AUTHORIZATION_SCOPE.md` | `d54da9d2eb8b0dd97155232af463eda37ab465e12833ea2b736b590c4771f2ca` | `d54da9d2eb8b0dd97155232af463eda37ab465e12833ea2b736b590c4771f2ca` | byte-identical |
| `authorization/ACTIVATION_REVIEW_v0.5.1.md` | `AdvancedRAGStudio-Activation-Review-v0.5.1.md` | `d3762509b5d845f279ed70305226d2a107b19bdf5ada418857b5ce351bb156ba` | `d3762509b5d845f279ed70305226d2a107b19bdf5ada418857b5ce351bb156ba` | byte-identical |
| `authorization/AUTHORIZATION_2026-12-11_FULL_PROJECT_ACTIVATION.md` | `(owner message, 2026-12-11)` | `b5f9f710fc96ad9d558e227b742abc25067041a69ba3922cb3d7697e4da81c59` | `b5f9f710fc96ad9d558e227b742abc25067041a69ba3922cb3d7697e4da81c59` | byte-identical |

The source hash is computed over the file as received, and the committed hash over the file as committed (LF). Reproduce with `sha256sum` on a checkout with `core.autocrlf=false`.

After the copy, `DECISION_REGISTER.md` and `plans/DECISION_GATES_REMAINING.md` were extended with later owner decisions (sections F and G; inline annotations), and `plans/DEPENDENCY_TARGET_MATRIX.md` gained section D. The hashes above describe the files as copied; `git log` gives the later history.
