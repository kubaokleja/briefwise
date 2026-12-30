"""Is a challenger really better than EWMA, or only by luck? Diebold-Mariano test on the daily losses.

Instruments move together, so the 36 losses of one day are not independent. The test therefore works on one
number per day (the mean loss difference over instruments) and allows for autocorrelation (Newey-West).
"""

import numpy as np
import pandas as pd
from scipy import stats

from briefwise_quant import metrics


def daily_qlike(predictions: pd.DataFrame) -> pd.Series:
    losses = metrics.qlike(predictions["variance"], predictions["ret"] ** 2)
    return losses.groupby(level="date").mean()


def diebold_mariano(challenger: pd.Series, baseline: pd.Series) -> float:
    """Two-sided p-value for equal mean loss."""
    difference = (challenger - baseline).dropna().to_numpy()
    days = len(difference)
    if days < 30:
        raise ValueError("Too few days to compare")
    centred = difference - difference.mean()
    lags = int(np.floor(days ** (1 / 3)))
    long_run = centred @ centred / days
    for lag in range(1, lags + 1):
        long_run += 2 * (1 - lag / (lags + 1)) * (centred[lag:] @ centred[:-lag]) / days
    if long_run <= 0:
        return 1.0  # identical forecasts
    statistic = difference.mean() / np.sqrt(long_run / days)
    return float(2 * stats.norm.sf(abs(statistic)))
