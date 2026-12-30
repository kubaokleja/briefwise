"""What the daily batch calls: fit on the history up to ``as_of`` and forecast the next trading day.

    from briefwise_quant.forecasting import forecast
    forecasts = forecast(prices)  # wide frame: DatetimeIndex, one adjusted-close column per ticker

The models refit on every call (seconds), so nothing has to be stored or loaded between runs (ADR 0046).
"""

import logging
from dataclasses import dataclass
from datetime import date

import numpy as np
import pandas as pd

from briefwise_quant import config, var
from briefwise_quant.models import registry
from briefwise_quant.models.base import WARMUP_DAYS, VolatilityModel
from briefwise_quant.returns import log_returns
from briefwise_quant.target import HORIZON_DAYS

MIN_RETURNS = 504  # the history the walk-forward evaluation started with (ADR 0044)

log = logging.getLogger(__name__)


@dataclass(frozen=True)
class Forecast:
    ticker: str
    as_of: date  # the forecast is for the first trading day after this day
    horizon_days: int  # 1
    predicted_vol: float  # daily standard deviation of the log return, NOT annualised
    var_95: float  # positive loss fraction over the horizon (0.025 = 2.5%)
    var_99: float
    model_name: str
    model_version: str
    data_through: date  # last close of this instrument that was used


def forecast(
    prices: pd.DataFrame, as_of: date | None = None, model: VolatilityModel | None = None
) -> list[Forecast]:
    """One forecast per instrument with enough history; instruments without it are skipped and logged."""
    model = model or registry.create(config.load()["selection"]["production"])
    prices = prices.sort_index()
    if as_of is not None:
        prices = prices[prices.index <= pd.Timestamp(as_of)]
    if prices.empty:
        raise ValueError(f"No prices up to {as_of}")
    as_of = as_of or prices.index[-1].date()

    returns = log_returns(prices)
    enough = returns.count() >= max(MIN_RETURNS, WARMUP_DAYS + var.MIN_RESIDUALS)
    if not enough.all():
        log.warning("Not enough history, no forecast for: %s", ", ".join(enough[~enough].index))
    returns = returns.loc[:, enough]
    if returns.empty:
        raise ValueError("No instrument has enough history")

    fitted = model.fit(returns)
    variance = fitted.variance(returns)
    quantiles = var.residual_quantiles(fitted.residuals(returns))
    result = []
    for ticker in returns.columns:
        last_close = prices[ticker].last_valid_index()
        latest = variance[ticker].dropna().iloc[-1]
        values = {
            level: var.value_at_risk(pd.Series([latest]), q[ticker]).iloc[0] for level, q in quantiles.items()
        }
        suffix = "+ewma-fallback" if ticker in fitted.fallbacks else ""
        result.append(
            Forecast(
                ticker=ticker,
                as_of=as_of,
                horizon_days=HORIZON_DAYS,
                predicted_vol=float(np.sqrt(latest)),
                var_95=float(values[0.95]),
                var_99=float(values[0.99]),
                model_name=model.name,
                model_version=f"{model.version}+var-{var.METHOD}{suffix}",
                data_through=last_close.date(),
            )
        )
    return result
