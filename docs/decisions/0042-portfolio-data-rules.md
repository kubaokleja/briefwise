# 0042. Portfolio data rules: derived weights, previous-close daily move, fail-soft unknown holdings

- Status: Accepted
- Date: 2026-12-30

## Context

Four doubts from the Domain Questions Log (2026-10-16, 2026-11-07) were due before `risk` becomes a third consumer of
the portfolio data ([DESIGN 6.3](../DESIGN.md#63-domain-model-sketch)). VaR multiplies weights by risk figures, so a
stale or inconsistent weight is a wrong number on screen. Decided by Claude under the M3 delegation of 2026-12-30.

- W1: `positions.weight` is stored, so it goes stale when prices move.
- W2: nothing guarantees that the weights of a portfolio sum to 1.
- W3: the daily move rounds each contribution before summing.
- W4: an unknown held instrument is "unpriced" in the daily move but throws in news and filing ingest.

## Options

**W1 / W2**
1. Keep the stored weight as a target (mandate) weight and derive a second, current weight where needed. Two numbers
   called "weight" invite mistakes, and the seed values were never a real mandate.
2. Derive the weight on read: quantity x latest close / priced total. One source of truth (quantity), sums to 1 by
   construction. Cost: reading a portfolio now needs prices (one lookup per position; 17 rows in total).
3. Store it and recompute it in the price job: a cache that can disagree with its inputs.

**W3**
1. Round per position, total = sum of the shown contributions: the column adds up; the error is below 0.00005
   percentage points per position.
2. Round only the total: slightly more exact, but the shown rows may not add up to the shown total.

**W4**
1. Fail soft everywhere with a warning: one data bug does not stop the morning run.
2. Fail loud everywhere: nothing is silently missing, but one bad ticker stops news for every portfolio.

## Decision

- W1 / W2: **option 2**. Flyway V22 drops `positions.weight`. A position without a price has no market value and no
  weight; the others' weights are shares of what could be priced, so consumers must say when something is unpriced.
- Daily move: weights are taken at the **previous close**, not the latest one. Only then is the weighted sum of the
  daily changes the portfolio's actual return (quantities are constant). The holdings view shows latest-close weights;
  the move table labels its column "Weight at previous close". The `pricedWeight` field is removed: the share of an
  unpriced holding cannot be known without its price.
- W3: **option 1**, unchanged.
- W4: **option 1** in the daily move, news ingest and filing ingest, each logging a warning. News selection gives an
  unpriced holding weight 0 (it stays held, sorts last).

## Consequences

- Weights now move with prices: the seeded portfolios are no longer exactly 30/15/15. Tests that need round weights
  insert matching closes (`TestPrices`).
- Without prices there are no weights at all; local and demo load the price snapshot on startup.
- A data bug can hide behind a warning. The UI shows the holding as unpriced, and the risk slice marks a portfolio
  VaR as incomplete.
- Revisit W1 if a mandate (target allocation) feature appears: that is a new field with its own name.
