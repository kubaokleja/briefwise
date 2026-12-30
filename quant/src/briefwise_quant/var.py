"""Value at Risk by filtered historical simulation (ADR 0045).

Convention, used by the backtest and the daily batch:

- horizon **1 day**, one instrument; - ``var_95`` / ``var_99`` are **positive fractions** of the position
value (0.025 = a 2.5% loss), simple-return terms, not annualised; - a **breach** is a day whose loss is
larger than the VaR.

Method "filtered" (the default, ``[var]`` in the config): divide past returns by the volatility forecast made
the day before (standardised residuals), take their empirical 5% / 1% quantile, and scale it by tomorrow's
forecast. The model supplies the *scale*, history supplies the *shape* (fat tails, skew), so no normal or t
distribution is assumed. Method "normal" takes the quantile of a standard normal instead.
"""

import numpy as np
import pandas as pd
from scipy import stats

from briefwise_quant import config

LEVELS = (0.95, 0.99)
METHOD: str = config.load()["var"]["method"]
MIN_RESIDUALS = 250  # fewer observations cannot place a 1% quantile at all


def residual_quantiles(
    residuals: pd.DataFrame, levels: tuple[float, ...] = LEVELS, method: str = METHOD
) -> dict[float, pd.Series]:
    """Lower-tail quantile of the standardised return per ticker, for each confidence level."""
    if method == "normal":
        return {level: pd.Series(stats.norm.ppf(1 - level), index=residuals.columns) for level in levels}
    if method != "filtered":
        raise ValueError(f"Unknown VaR method: {method}")
    counts = residuals.count()
    if (counts < MIN_RESIDUALS).any():
        short = ", ".join(counts[counts < MIN_RESIDUALS].index)
        raise ValueError(f"Fewer than {MIN_RESIDUALS} residuals for: {short}")
    return {level: residuals.quantile(1 - level) for level in levels}


def value_at_risk(variance: pd.Series | pd.DataFrame, quantile: pd.Series | float):
    """Loss fraction from a variance forecast and a (negative) residual quantile of log returns."""
    return (1 - np.exp(quantile * np.sqrt(variance))).clip(lower=0)


def loss(log_return: pd.Series | pd.DataFrame):
    """Simple-return loss of a log return: positive when the price fell."""
    return 1 - np.exp(log_return)
