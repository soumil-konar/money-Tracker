# ADR 0001: Keep money amounts as `Double` (for now)

- Status: Accepted
- Date: ticket ARCH-04 (Sprint 4)

## Context

Amounts and balances are stored as `Double` rupees (`TransactionEntity.amount`,
`availableBalance`, `AccountEntity.currentBalance`, budgets, subscriptions, scheduled
transactions). Binary floating point can't represent most paise values exactly, so running
balances could drift. A ledger that shows "balance proofs" should match the bank to the paisa.

The alternative is storing `Long` paise: a Room migration 13 -> 14 touching five tables, every
DAO aggregate, the backup format, parsers, the AI clients and most of the UI. Roughly 3-5 days
of work, with real risk to users' existing data.

## Measurement

Running balances were simulated with IEEE-754 doubles (the same arithmetic Kotlin/JVM uses):
random amounts from ₹0.01 to ₹50,000.00, a random mix of debits and credits, compared against
exact integer paise after every step.

| Transactions | Max drift at any step | Final balance | Shown at 2 decimals |
|---|---|---|---|
| 1,000 | 1.2e-8 rupees | -₹76,10,739.23 | 0 mismatches |
| 10,000 | 1.6e-7 rupees | -₹8,63,48,471.66 | 0 mismatches |
| 100,000 | 8.8e-6 rupees | -₹84,34,72,983.48 | 0 mismatches |

The worst drift is about 1/1,000 of a paisa after 100,000 transactions with balances in the
hundreds of crores. A heavy user logs a few thousand transactions a year.

Code review of the ledger paths found no exact `==` comparison on a *summed* balance:

- Exact comparisons (`IngestTransactionUseCase` dedupe, `findSimilarTransaction`) compare single
  amounts parsed from message text, which are identical doubles.
- Transfer pairing already uses a tolerance (`abs(a - b) < 0.01`), bill matching `< 1.0`.
- Balance proofs anchor on the bank-reported balance and add a short delta, so drift resets at
  every new "Avl bal" message.
- All display goes through `asCurrency()` (2 decimals).

## Decision

Keep `Double`. Don't migrate to `Long` paise now.

Rules that keep this safe:

1. Never compare summed or computed money with `==`; use a tolerance of at least 0.005 rupees.
2. Round to 2 decimals only at display or export, not between steps of a calculation.
3. `MoneyPrecisionTest` checks the drift bound on every CI run.

## Revisit when

- A user-visible paisa mismatch is reported, or
- multi-currency or interest/fee calculations (division, percentages compounded over time) are
  added, or
- a Room migration is needed anyway; amounts could move to `Long` paise in the same migration.
