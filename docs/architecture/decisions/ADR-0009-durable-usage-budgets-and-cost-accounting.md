# ADR-0009: Durable usage budgets and cost accounting

- **Status:** Proposed for detailed architecture approval at G2 (AC-M2-01). DR-BUDGET-01 allocated durable and distributed budgets to M3.1 (owner decision, 2026-12-11).
- **Date:** 2026-12-12
- **Requirements:** FR-MDL-014, FR-OBS-007, NFR-COST-001, DR-BUDGET-01.

## Decision

1. **Usage ledger.**
   - `rag_usage_ledger` is append-only: a `RESERVED` row is written before each provider call and an `ADJUSTMENT` row once the actual usage is known. Each row records:
     - time, subject, trace id, model config id and kind (embedding or generation);
     - the entry type (`RESERVED` or `ADJUSTMENT`);
     - input and output tokens and cost (an adjustment may be negative);
     - the price version.
   - It is append-only for the query role (INSERT and SELECT).
2. **Budgets enforced from the ledger.** Before a provider call, `BudgetGuard` checks in one statement:
   - the per-request token budget (`rag.budget.per-request-tokens`);
   - the per-subject daily token and cost budget;
   - the global daily cost budget.

   It sums today's ledger rows (UTC day, an index on day and subject) and compares them with the configuration. A breach aborts **before** the call with `BUDGET_EXCEEDED` (HTTP 429, `Retry-After` to the next UTC day; FR-MDL-014) and increments `rag.budget.rejections`.

   **Concurrency.** A transaction-scoped advisory lock on the ledger serialises the check-and-reserve (one lock rather than one per subject, because the global budget spans all subjects; the critical section is one aggregate and one insert). The reservation row carries the estimated tokens. After the call an adjustment row records the difference, and no row is ever updated. This makes the budget correct across restarts and across instances sharing the database. The M1.4 process-local limits stay as a first line of defence, and DR-BUDGET-01's single-instance constraint is lifted for these budgets.
3. **Prices.** A price table is a registry version of kind `PRICE` (ADR-0005): `price:<name>:<hash>`, whose body maps a model id to its price per 1,000 input and output tokens.
   - It is built from configuration (`rag.pricing.*`). Local and synthetic models are priced at 0.00. Cloud prices are entered by the owner as configuration; **no price is invented**.
   - Changing a price creates a new version, and every ledger row and trace records the version it used (FR-OBS-007).
   - **With cloud calls enabled, a cloud model without a configured price fails closed: no call.** This is a behaviour change for owners who enable cloud calls. They must also configure prices, so that cost is tracked for 100% of calls (NFR-COST-001).

4. **Metrics.** `rag.usage.tokens` and `rag.usage.cost` are published from the ledger writes, and the trace row carries the request's usage.

## Consequences

- Durable budgets cost one indexed aggregate query per provider call. With cloud calls disabled by default and HD-16 in force, the provider calls in CI are doubles, and the budget tests use them.
