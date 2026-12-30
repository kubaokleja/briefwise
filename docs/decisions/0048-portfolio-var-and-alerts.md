# 0048. Portfolio VaR and risk alerts (P3, A1, E1)

- Status: Accepted
- Date: 2026-12-30

## Context
[DESIGN 7.2](../DESIGN.md#72-morning-pipeline-and-risk-batch-m3): every portfolio gets a VaR and the RM sees an alert
when risk jumps. No LLM.

## Options

**P3 portfolio VaR at 95%.** Backtest: the three seeded portfolios with fixed quantities, price snapshot, the 750
trading days from the 505th return on; each figure uses only earlier days. Share of days that lost more than the VaR
(target 5%), Conservative / Balanced / Growth:

| Method | 95% breaches | 99% breaches (target 1%) |
|---|---|---|
| Weighted sum of instrument VaRs (no diversification) | 0.3 / 1.2 / 3.1% | 0.1 / 0.4 / 0.7% |
| **EWMA covariance, normal quantile (lambda 0.94)** | 4.3 / 5.1 / 5.2% | 1.3 / 1.7 / 2.3% |
| Filtered historical simulation of the portfolio series | 5.3 / 4.7 / 5.5% | 0.8 / 1.7 / 1.9% |

The weighted sum overstates risk. The other two are equally close to 5%, so the simpler one wins. At 99% the normal
tail is too thin, so **no 99% portfolio figure is shown**.

**A1 alert rules.** Volatility spike: against the 60-day average of past forecasts (none exist for the first 60 days)
or against the realised volatility of the last 60 returns (available at once). VaR breach and portfolio limit: as in
PLANNING.

**E1** An in-process `RiskAlertRaised` event; a Kafka topic only when a consumer needs one ([ADR 0011](0011-news-outbox-relay-key-and-idempotency.md)).

## Decision
- Portfolio VaR is computed in Java on demand (`PortfolioVar`): today's weights, shared trading days, last 730
  calendar days. Instrument forecasts stay in Python; this is one recursion and needs no fitting.
- `VOL_SPIKE`: forecast volatility above 1.5 x realised volatility (root mean square) of the last 60 returns.
- `VAR_BREACH`: the day's loss is larger than the 95% VaR forecast the trading day before (from the second batch on).
- `PORTFOLIO_VAR_LIMIT`: above 1.5% (conservative), 2.0% (balanced), 3.5% (growth). In the backtest that is 3%, 5%
  and 5% of days: stressed periods, not every day. These are stand-ins for a bank's mandate limits.
- Only instruments somebody holds are checked. One alert per rule, subject and day, kept with its model and
  `data_through`. "Open" alerts are those of the newest batch day; there is no acknowledge state.
- Alert texts are fixed templates, checked by `compliance.checkText`; a rejected one is dropped and fails the job.
- The `risk-alerts` job fails when the batch is missing or older than the prices.

## Consequences
- The limits were set after looking at the backtest distribution; they are policy choices, not a validated model.
- A portfolio above its limit raises a new alert every day it stays there.
- A holding with a short history shortens the series for the whole portfolio.
