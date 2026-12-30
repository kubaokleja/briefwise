"""EWMA (RiskMetrics): the baseline every other model has to beat.

``h_{t+1} = lambda * h_t + (1 - lambda) * r_t^2``. One fixed parameter, nothing estimated: recent days weigh
more, so the forecast follows volatility clustering. It has no long-run level to revert to (GARCH adds
that).
"""

from dataclasses import dataclass

import pandas as pd

from briefwise_quant import config
from briefwise_quant.models.base import Recursion, RecursionModel

RISKMETRICS_LAMBDA: float = config.load()["ewma"]["lambda"]


def ewma_recursion(lam: float = RISKMETRICS_LAMBDA) -> Recursion:
    if not 0 < lam < 1:
        raise ValueError("lambda must be between 0 and 1")
    return Recursion(omega=0.0, alpha=1 - lam, beta=lam)


def ewma_variance(returns: pd.DataFrame, lam: float = RISKMETRICS_LAMBDA) -> pd.DataFrame:
    return EwmaModel(lam).fit(returns).variance(returns)


@dataclass(frozen=True)
class EwmaModel:
    lam: float = RISKMETRICS_LAMBDA
    name: str = "ewma"

    @property
    def version(self) -> str:
        return f"1-lambda{self.lam}"

    def fit(self, returns: pd.DataFrame) -> RecursionModel:
        recursion = ewma_recursion(self.lam)
        return RecursionModel({t: recursion for t in returns.columns})
