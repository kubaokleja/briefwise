# 0047. How the Python batch writes forecasts (D2)

- Status: Accepted
- Date: 2026-12-30

## Context
Java owns the schema and reads the forecasts; Python fits the models ([DESIGN 6.1](../DESIGN.md#61-overview),
[7.2](../DESIGN.md#72-morning-pipeline-and-risk-batch-m3)). The two must not drift apart silently, and a reader must
never see half a batch.

## Options
1. **psycopg and plain SQL**, upsert, one transaction per batch. One small dependency; SQL is visible and testable.
2. SQLAlchemy / `DataFrame.to_sql`: more convenient, a large dependency, and upsert needs dialect code anyway.
3. The batch writes a CSV and a Java job imports it, like prices: no database access from Python, but another job,
   and DESIGN names the table as the contract.

## Decision
Option 1 (`psycopg` 3).
- `risk_forecasts`: unique per ticker, day, horizon and model; a re-run updates. Ticker, not a foreign key into the
  market context.
- `quant_runs`: one row per batch, `SUCCEEDED` in the same transaction as its forecasts, `FAILED` with the error
  otherwise, so Java can tell a stale batch from a quiet one.
- The statements are files in `quant/src/briefwise_quant/sql/`. `RiskFacadeIT` runs the same files against the
  Flyway schema: the contract test, with no new dependency.
- Connection from the variables the app already uses (`NEON_JDBC_URL`, `NEON_DB_USER`, `NEON_DB_PASSWORD`).

## Consequences
- The contract test does not exercise psycopg's type adaptation; a manual run against a throwaway Postgres did
  (2026-12-30: 36 forecasts, second run updated them).
- The batch uses the application's database user, which may write every table. A role limited to reading prices and
  writing these two tables is a Neon change for the maintainer (production would require it).
- A failure to reach the database leaves no `FAILED` row; the missing run for the day is the signal.
