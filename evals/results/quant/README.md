# Volatility and VaR evaluation

    cd quant
    uv run python -m briefwise_quant.evaluate

Reads the price snapshot in `data/prices/`, runs a walk-forward evaluation and writes `latest.json` and `latest.md`.
No network, no LLM, cost 0. Choices live in `quant/src/briefwise_quant/model_config.toml`.

- **Walk-forward:** fit on everything up to a day, forecast the following days, move on. It imitates how the model is
  used. The leakage check (`quant/tests/test_leakage.py`) replaces the future with noise and requires every earlier
  forecast to stay the same ([ADR 0044](../../../docs/decisions/0044-forecast-horizon-target-and-walk-forward.md)).
- **QLIKE:** `ln(forecast variance) + squared return / forecast variance`. Lower is better. Under-forecasting risk
  costs more than over-forecasting it. Negative values are normal; only differences count.
- **MSE x1e8:** squared error on variance. Dominated by the few most volatile days and instruments.

## Slice 2: the baseline

1. We measured how well a simple rule (EWMA: recent days count more) predicts each instrument's next-day swing.
2. The test covers 749 trading days, and each forecast was made using only what was known the evening before.
3. The numbers in `latest.md` are error scores that mean nothing on their own; they are the bar to beat.
4. For an RM, this baseline already says which positions are likely to move more tomorrow than others.
5. It does not say which direction they will move, and no model here tries to.
