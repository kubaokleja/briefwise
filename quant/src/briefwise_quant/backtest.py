"""VaR backtests (ADR 0045).

A 95% VaR should be breached on about 5% of days, and the breaches should not come in clusters.

- **Kupiec** (proportion of failures): is the number of breaches compatible with 5%?
- **Christoffersen** (independence): is a breach more likely the day after a breach?

Both are likelihood ratio tests with one degree of freedom. A small p-value rejects the model.
"""

from dataclasses import dataclass

import numpy as np
from scipy import stats
from scipy.special import xlogy

SIGNIFICANCE = 0.05


@dataclass(frozen=True)
class BacktestResult:
    observations: int
    breaches: int
    rate: float
    kupiec_p: float
    christoffersen_p: float

    def passed(self, significance: float = SIGNIFICANCE) -> bool:
        return self.kupiec_p > significance and self.christoffersen_p > significance


def _log_likelihood(zeros: int, ones: int, probability: float) -> float:
    return float(xlogy(zeros, 1 - probability) + xlogy(ones, probability))  # 0 * ln 0 counts as 0


def _p_value(statistic: float) -> float:
    return float(stats.chi2.sf(max(statistic, 0.0), df=1))


def kupiec(observations: int, breaches: int, expected: float) -> float:
    """p-value of the proportion-of-failures test."""
    if observations <= 0:
        raise ValueError("No observations")
    observed = breaches / observations
    statistic = -2 * (
        _log_likelihood(observations - breaches, breaches, expected)
        - _log_likelihood(observations - breaches, breaches, observed)
    )
    return _p_value(statistic)


def christoffersen(breaches: np.ndarray) -> float:
    """p-value of the independence test on a boolean breach series in time order."""
    series = np.asarray(breaches, dtype=bool)
    before, after = series[:-1], series[1:]
    n00 = int((~before & ~after).sum())
    n01 = int((~before & after).sum())
    n10 = int((before & ~after).sum())
    n11 = int((before & after).sum())
    if n01 + n11 == 0 or n10 + n11 == 0:
        return 1.0  # no breach followed by anything: no evidence of clustering
    after_calm = n01 / (n00 + n01)
    after_breach = n11 / (n10 + n11)
    overall = (n01 + n11) / (n00 + n01 + n10 + n11)
    statistic = -2 * (
        _log_likelihood(n00 + n10, n01 + n11, overall)
        - _log_likelihood(n00, n01, after_calm)
        - _log_likelihood(n10, n11, after_breach)
    )
    return _p_value(statistic)


def backtest(breaches: np.ndarray, level: float) -> BacktestResult:
    series = np.asarray(breaches, dtype=bool)
    count = int(series.sum())
    return BacktestResult(
        observations=len(series),
        breaches=count,
        rate=count / len(series),
        kupiec_p=kupiec(len(series), count, 1 - level),
        christoffersen_p=christoffersen(series),
    )
