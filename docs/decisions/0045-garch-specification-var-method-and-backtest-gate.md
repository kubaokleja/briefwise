# 0045. GARCH specification, VaR method and backtest gate

- Status: Proposed (the recommendation below is implemented; the user decides)
- Date: 2026-12-30

## Context

M3 slice 3 ([DESIGN 7.2](../DESIGN.md#72-morning-pipeline-and-risk-batch-m3), [10](../DESIGN.md#10-evaluation-strategy)).
Fixed by DESIGN / PLANNING: GARCH(1,1) as a candidate, Kupiec and Christoffersen at p > 0.05, "no worse than the
baseline", VaR at 95% with 99% reported, per instrument. Open: the GARCH variant, how to turn a volatility into a
VaR, and how many of the 36 instruments must pass the tests. All three are in `model_config.toml`.

## Options

**G1 GARCH variant**

| Option | Cost |
|---|---|
| **GARCH(1,1), zero mean, Student-t errors (recommended)** | ignores that falls raise volatility more than rises |
| GJR-GARCH (`asymmetric = true`) | one more parameter per instrument to estimate; not measured |
| Normal errors (`distribution = "normal"`) | parameters react more to single outliers; not measured |

**R1 VaR method**

| Option | Cost |
|---|---|
| **Filtered historical simulation (recommended)** | needs at least 250 days of history; the tail comes from the past only |
| Normal quantile (`method = "normal"`) | simplest to explain; assumes thin tails, so it tends to under-state 99% VaR; not measured |
| Parametric Student-t | one more estimated parameter (degrees of freedom) per instrument; not implemented |

**B1 gate across instruments** (36 instruments, two tests each)

| Option | Cost |
|---|---|
| **At least 80% of instruments pass both at 95% (recommended)** | up to 7 instruments may have a bad VaR and the model still passes |
| All 36 pass | a correct model fails this most of the time: about one instrument in ten fails one of two 5% tests by chance |
| Pooled breach rate only | hides instruments whose VaR is wrong in opposite directions, and clustering |

## Decision (recommended, awaiting the user)

The bold options. The 80% share was written into the code before the first VaR run and has not been changed. GARCH
estimates use `arch`; the recursion is our own, so forecasts cannot see the future. An estimate that does not converge
or is not stationary uses EWMA for that instrument and block, and is counted.

## Result (test period 2023-10-23 to 2026-10-16)

`evals/results/quant/latest.md` at the commit of this ADR: GARCH QLIKE is 0.036 below EWMA (better on 30 of 36
instruments, Diebold-Mariano p = 0.007). At 95% VaR, 32 of 36 pass both tests (EWMA 34); both models pass the gate.
At 99% GARCH is worse than EWMA (30 vs 34 pass both). 189 forecasts used the fallback (ORCL, INTC, BA, AGG).
GARCH is worse than EWMA on AGG, GLD, NVDA, TLT, UNH and XOM.

## Consequences

- GARCH forecasts volatility better; its VaR backtests are slightly worse than EWMA's. Both are reported.
- The rule that picks the production model is in ADR 0046.
- Trying the unmeasured variants on the same test period and keeping the best would tune to the test data; change one
  only for a stated reason and record it.
