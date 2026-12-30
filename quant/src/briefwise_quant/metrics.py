"""Forecast losses on variance (Patton 2011: QLIKE and MSE rank models correctly with a noisy but unbiased
proxy).
"""

import numpy as np
import pandas as pd

VARIANCE_FLOOR = 1e-10  # a forecast of 0 would make QLIKE infinite


def qlike(forecast_variance: pd.Series, realised: pd.Series) -> pd.Series:
    """``ln(h) + r^2 / h``. Lower is better; punishes under-forecasting more than over-forecasting.

    This form stays finite for a zero return. It differs from other QLIKE forms only by a term that does not
    depend on the forecast, so only *differences* between models mean something (the value itself is
    negative).
    """
    h = forecast_variance.clip(lower=VARIANCE_FLOOR)
    return np.log(h) + realised / h


def mse(forecast_variance: pd.Series, realised: pd.Series) -> pd.Series:
    """Squared error on variance, per observation."""
    return (forecast_variance - realised) ** 2
