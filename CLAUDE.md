# CLAUDE.md

Claude Code follows [AGENTS.md](AGENTS.md). It holds the binding rules for every agent in this repository, and the governance documents it links to are authoritative.

Additional notes for Claude Code sessions:

- Resume from [docs/execution/EXECUTION_STATE.json](docs/execution/EXECUTION_STATE.json). Do not wait for a new milestone prompt when the state names eligible authorized work.
- Stop only for:
  - a material escalation;
  - an unsatisfied mandatory dependency or owner decision;
  - a merge gate (independent review, owner acceptance, manual merge).
- Hand off with the exact head, the CI run ids, the test counts and every OPEN item with its blocking decision.
