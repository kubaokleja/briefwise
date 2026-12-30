# 0043. Daily price refresh: full history download, upsert, refuse partial histories

- Status: Accepted
- Date: 2026-12-30

## Context

Prices end at the committed snapshot's last day ([ADR 0004](0004-market-price-source-yfinance-snapshot.md)). M3 needs
them daily. `close` is the **adjusted** close: every dividend or split rescales all earlier closes, and Flyway-owned
`daily_prices` is written by Java only ([DESIGN 7.2](../DESIGN.md#72-morning-pipeline-and-risk-batch-m3)). The old
import is insert-only (`ON CONFLICT DO NOTHING`), so it would keep the old basis. Decided by Claude under the M3
delegation of 2026-12-30.

## Options

1. **Trailing window upsert** (last N days): cheap, but after a dividend the refreshed days are on a new basis and the
   older ones on the old, so the join looks like a price drop. Wrong returns, wrong volatility.
2. **Trailing window, full download only for tickers whose overlap changed**: correct and light, more code and a
   second code path that runs rarely (so it breaks unnoticed).
3. **Full history every run, rewrite only changed rows**: one path, always consistent. About 45k rows are downloaded
   (one batched yfinance call) and compared; only changed rows are written.
4. **Delete and reload**: simplest, but a failed download leaves no prices.

## Decision

**Option 3.**
- `morning-pipeline.yml` runs `briefwise_quant.prices --start 2021-10-18 --end <today>` into `$RUNNER_TEMP`, then the
  job `price-import` with `briefwise.market.price-snapshot.directory` pointing there. `--end` is exclusive, so an
  unfinished bar is never stored.
- `MarketFacade.refreshPrices()` inserts new dates and updates rows whose close or volume differ.
- **Guard:** a ticker whose new history lacks any stored date is rejected as a whole (it would splice two bases); the
  other tickers are still taken. The job fails if a ticker was rejected or no file was read.
- The committed `data/prices/` stays pinned for CI, demo and evals; startup import stays insert-only.
- A failed price step does not stop the news step; the workflow run still ends red.

## Consequences

- If the source drops a date for good, that ticker stays rejected and its prices go stale until someone deletes its
  rows and reruns. Visible, not silent; the risk slice also flags stale data.
- Updated rows leave dead tuples in Neon; autovacuum handles this volume (a dividend rewrites about 1,250 rows).
- Yahoo from a GitHub runner can be throttled; the run then fails and the next day's run catches up.
- Revisit for licensed market data (see the production-readiness review).
