"""Walk-forward evaluation (ADR 0044): expanding window, periodic refit, one-day-ahead forecasts.

At every refit origin the model is fitted on all returns up to that day; it then forecasts each following
day with those parameters until the next refit. A forecast made at the close of t only uses returns up to t,
and a training label is never later than the refit origin, so nothing from the evaluated day leaks into its
forecast.
"""

from collections.abc import Iterator

import pandas as pd

from briefwise_quant import config, var
from briefwise_quant.models.base import VolatilityModel

FIRST_ORIGIN: int = config.load()["walkforward"]["first_origin"]
REFIT_EVERY: int = config.load()["walkforward"]["refit_every"]


def splits(
    n_days: int, first_origin: int = FIRST_ORIGIN, refit_every: int = REFIT_EVERY
) -> Iterator[tuple[int, int]]:
    """Yields (first, last) forecast origin positions of each block; the model is fitted at ``first``.

    The last day has no next-day outcome, so it is never an origin.
    """
    last_origin = n_days - 2
    for start in range(first_origin, last_origin + 1, refit_every):
        yield start, min(start + refit_every - 1, last_origin)


def run(
    model: VolatilityModel,
    returns: pd.DataFrame,
    first_origin: int = FIRST_ORIGIN,
    refit_every: int = REFIT_EVERY,
) -> pd.DataFrame:
    """Out-of-sample forecasts per (target date, ticker): variance, VaR, realised return, fallback flag."""
    blocks = []
    for start, end in splits(len(returns), first_origin, refit_every):
        history = returns.iloc[: start + 1]
        fitted = model.fit(history)
        quantiles = var.residual_quantiles(fitted.residuals(history))
        variance = fitted.variance(returns.iloc[: end + 1]).iloc[start : end + 1]
        outcome = returns.iloc[start + 1 : end + 2]
        variance = variance.set_axis(outcome.index)  # row = day being forecast
        block = pd.concat(
            {"variance": variance.stack(future_stack=True), "ret": outcome.stack(future_stack=True)}, axis=1
        )
        for level, quantile in quantiles.items():
            forecast = var.value_at_risk(variance, quantile)
            block[f"var_{level * 100:.0f}"] = forecast.stack(future_stack=True)
        block["fallback"] = block.index.get_level_values(1).isin(fitted.fallbacks)
        blocks.append(block)
    if not blocks:
        raise ValueError("Not enough history for a single forecast")
    result = pd.concat(blocks)
    result.index.names = ["date", "ticker"]
    return result.dropna(subset=["variance", "ret"])
