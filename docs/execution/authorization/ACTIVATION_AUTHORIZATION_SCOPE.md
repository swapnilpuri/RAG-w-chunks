# Proposed final consolidated implementation authorization scope (v0.5)

**This is a proposal, NOT an authorization.** Nothing here starts M1.4.

## Proposed wording for the owner

> I authorize consolidated implementation of AdvancedRAGStudio **M1.4 through M18, plus M19 deployment readiness**, under the approved Full-Project Autonomous Engineering model and the master prompt v0.5, with these conditions:
>
> 1. **Merge gates G1 (after M1.4), G2 (after M3.2), G3 (after M6.3), G5 (after M12) and G7 (after M19 readiness).** Each needs independent review, corrections, green exact-head CI on the 3 required checks, my acceptance, my manual merge, and post-merge verification. G4 and G6 are internal checkpoints. Work after a gate starts only after that gate's post-merge verification.
> 2. **Dependencies:** exactly the HD-08b targets in DEPENDENCY_TARGET_MATRIX.md. No framework-major change (Boot, Spring AI, Camel, Java range, Angular major) without a separate exception. The Angular 20→21→22 migration in M2 needs separately approved exact targets.
> 3. **No `tar` override.** DR-TAR-01 governs AC-M1.4-03.
> 4. **CI:** the new lanes fail the existing required check. No ruleset, permission or settings change. The dependency-graph action pin change (DR-DEPGRAPH-01) is allowed only as specified.
> 5. **Data and providers:**
>    - No access to the protected legacy database or volume; AC-M1.1-07 stays OPEN.
>    - No paid or external AI-provider calls.
>    - Local inference only within the approved bounds, on synthetic data.
>    - No training; no deployment beyond the disposable local Compose and kind/Helm.
> 6. **Owner decision checkpoints** (DECISION_GATES_REMAINING.md §B–C) block their dependent work when it is reached.
> 7. UI work follows the verified Wireframes v1.0 package (WIREFRAME_VERIFICATION.md) as the design reference. Prototype behaviour is not acceptance evidence.
> 8. All acceptance criteria and carry-forwards stay binding. Register statuses change only at gates. No test or security control may be weakened.

## Why this scope

- M1.4 is fully specified: M1.4_VERIFICATION_PLAN.md, approved targets, HD-03 and HD-11a decided.
- Its inputs are verified (§B of the handoff).
- The gate structure preserves every milestone dependency.
- The wireframe package has now been supplied and verified (2026-12-11), so no input is unverified.

## Alternatives

- **Narrower:** authorize M1.4 only, up to G1. This costs one extra authorization round. The advantage is that the owner can review the `tar` and spec outcomes before M2.
- **Wider:** none recommended. M19 go-live, actual fine-tuning, the legacy assessment and paid providers stay out of scope.
