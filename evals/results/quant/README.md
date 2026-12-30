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

## Slice 3: GARCH and Value at Risk

1. We compared a model that learns each instrument's behaviour (GARCH) with the simple EWMA rule over 749 days.
2. GARCH predicted next-day swings better on 30 of 36 instruments, and the gain is unlikely to be luck (p = 0.007).
3. A 95% VaR of 2% means: on about 19 days in 20 the position should not lose more than 2% in a day.
4. Both models were breached on about 5% of days, as promised; GARCH misjudged 4 instruments and EWMA 2.
5. For the rarer 99% level GARCH was weaker than EWMA, so an RM should treat extreme-loss figures with caution.

## Slice 4: LightGBM and the choice of model

1. We tested whether a machine learning model (LightGBM) predicts next-day swings better than the two simpler ones.
2. It did not: it ties the simple EWMA rule and is clearly behind GARCH.
3. So the daily figures an RM sees come from GARCH, a model that can be explained in one sentence: recent shocks
   raise the expected swing, which then drifts back to the instrument's usual level.
4. The models read prices only, so they cannot warn about tomorrow's earnings report or a court ruling.
5. Treat the VaR as a normal-day yardstick, not as the worst case.

## MLflow (optional)

    cd quant
    uv run --group research python -m briefwise_quant.evaluate --track
    uv run --group research mlflow ui --backend-store-uri sqlite:///mlflow.db

`--check` makes the command exit 1 when the model in the config is not the one the selection rule picks.
