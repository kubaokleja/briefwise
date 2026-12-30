"""The forecast target (ADR 0044).

Horizon: **1 trading day**. Unit: **daily variance of the log return** (volatility = its square root, not
annualised). True variance is never observed; the proxy for day t+1 is the squared return ``r_{t+1}^2``
(mean assumed zero). The proxy is very noisy but unbiased, which is what the QLIKE and MSE losses need.
"""

import pandas as pd

HORIZON_DAYS = 1
TRADING_DAYS_PER_YEAR = 252


def next_day_squared_return(returns: pd.DataFrame) -> pd.DataFrame:
    """Row t holds ``r_{t+1}^2`` (the label for a forecast made at the close of t). The last row is unknown.
    """
    return (returns**2).shift(-1)
