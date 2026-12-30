# 0044. Forecast horizon, volatility target and walk-forward scheme

- Status: Proposed (the recommendation below is implemented; the user decides)
- Date: 2026-12-30

## Context

M3 forecasts volatility and VaR ([DESIGN 7.2](../DESIGN.md#72-morning-pipeline-and-risk-batch-m3),
[10](../DESIGN.md#10-evaluation-strategy)). [DESIGN 18](../DESIGN.md#18-open-questions) left the horizon open. The data
is five years of adjusted daily closes (ADR 0004): no intraday prices.

## Options

**H1 horizon**
1. 1 trading day: matches the daily pipeline and the daily move, no overlapping labels.
2. 5 days: smoother target, but overlapping labels (needs an embargo, inflates apparent sample size) and a second
   VaR number to explain.
3. Both: twice the backtests and gates.

**T1 target from close-only data**
1. Squared daily log return `r_{t+1}^2`: unbiased, very noisy.
2. 5-day sum of squared returns: less noisy, but it is a 5-day target.
3. Range estimators (Parkinson, Garman-Klass): much less noisy, need high / low, which the snapshot does not have.

**V1 walk-forward**
1. Expanding window, refit every 21 days: uses all history; old regimes keep their weight.
2. Rolling window (for example 756 days): adapts faster, but 1-year-old data is all a 2023 origin would have left to
   drop, and GARCH estimates get unstable on short windows.
3. Daily refit: closest to production, about 20 times the cost, no visible benefit for these models.

## Decision (recommended, awaiting the user)

QLIKE, MSE and the EWMA baseline are fixed by DESIGN 10 and PLANNING. The three choices to decide:

| Choice | Recommended | Cost of the recommendation | Alternative and its cost | How to change |
|---|---|---|---|---|
| Horizon | 1 day | no "risk this week" number | 5 days: overlapping labels need an embargo, a second set of backtests, about 2x run time | code (`target.py`, `walkforward.py`) |
| Target proxy | squared daily return | very noisy, so real improvements look small | 5-day sum: that is a 5-day forecast; range estimators: need high / low, a new price snapshot and importer columns | code (`target.py`) |
| Walk-forward | expanding, first forecast after 504 days, refit every 21 | old regimes never drop out | rolling 756: adapts faster, unstable GARCH early on; daily refit: about 20x run time | `[walkforward]` in `model_config.toml` (window type needs code) |

- Horizon **1 day** (option H1.1).
- Target: **daily variance of the log return**, proxy `r_{t+1}^2`, mean assumed zero. Forecasts are stored as **daily**
  volatility (not annualised); multiply by `sqrt(252)` for display.
- Losses: **QLIKE** `ln(h) + r^2/h` and MSE on variance, per instrument and averaged over instruments. Both rank models
  correctly despite the noisy proxy (Patton 2011).
- **Expanding window**, first forecast after 504 days, refit every 21 days. Test period 2023-10-23 to 2026-10-16
  (749 days). No embargo: with a 1-day label, the last training label is the return of the refit day itself.
- Baseline: **EWMA** with the RiskMetrics lambda 0.94, not estimated.

## Consequences

- QLIKE values are negative and have no meaning on their own; only differences between models on the same data do.
- The noisy proxy means real improvements look small and need a significance test (ADR 0046).
- A 5-day view ("risk this week") is not available. Revisit if the brief (M4) needs it.
