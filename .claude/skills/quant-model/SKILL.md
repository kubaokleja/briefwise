---
name: quant-model
description: Use when adding or changing a forecasting model in quant/ (e.g. "try GJR-GARCH", "add a feature to LightGBM", "change the VaR method", "forecast 5 days", "change an alert threshold"). Covers the walk-forward backtest, the leakage tests that come first, comparison with the EWMA baseline, the VaR gate, MLflow tracking and the batch contract with the Java app. Pattern first implemented by hand in M3 (ADR 0044-0048).
---

# Quant model

Reference: `quant/src/briefwise_quant/`, ADR 0044 (horizon, target, walk-forward), 0045 (GARCH, VaR, gate),
0046 (LightGBM, selection, MLflow), 0047 (batch contract), 0048 (portfolio VaR, alerts).

## Rules
- Record each choice in an ADR with options and trade-offs. Ask before the sentiment feature, a paid run or a
  dependency PLANNING does not name.
- **Leakage tests come before any model result.** A new model or feature goes into `tests/test_leakage.py`: replacing
  the data after a date with noise must leave every earlier forecast unchanged, and one deliberately leaky input
  must fail.
- Report every model against the EWMA baseline. A simpler model that ties wins.
- Never lower the gate to get a model through. Report the failure.
- After each quant change, explain in five plain sentences what was measured and what it means for an RM.

## Steps
1. Model in `models/`, same interface as the others; settings in `model_config.toml`.
2. Leakage tests, then unit tests with hand-computed values.
3. Walk-forward (`walkforward.py`): QLIKE and Diebold-Mariano against EWMA (`compare.py`, `metrics.py`), VaR
   coverage and independence per instrument (`var.py`, `backtest.py`). Results go to `evals/results/quant/`.
4. Changing the production model: new `model_version`, so old and new forecasts can be told apart.
5. Batch contract (`batch.py`, `db.py`, `sql/`): Python reads prices and writes `risk_forecasts` and `quant_runs`,
   nothing else. The SQL files are run by `RiskFacadeIT` against the Flyway schema; a column change needs a
   migration (`flyway-migration` skill).
6. Portfolio VaR and alert rules live in Java (`risk/domain/model`), thresholds in
   `briefwise.risk.alerts.*`. Alert texts are fixed templates that pass `compliance.checkText`.
7. Verify: `ruff check`, `pytest` in `quant/`, `./mvnw verify` in `app/` if the contract changed. Update
   `docs/ai-notes/volatility-forecasting.md`.
