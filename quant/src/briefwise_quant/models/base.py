"""The model contract shared by the walk-forward evaluation and the daily batch.

``fit`` sees only the history it is given. ``variance`` is *causal*: row t is the forecast for day t+1 and
uses returns up to and including t only, whatever later rows the frame holds. Tests check that for every
model.
"""

from dataclasses import dataclass, field
from typing import Protocol

import pandas as pd

# Days used to start a variance recursion. Rows inside this window are warm-up and never evaluated.
WARMUP_DAYS = 66


class FittedModel(Protocol):
    fallbacks: frozenset[str]
    """Tickers whose estimation failed and that use the EWMA fallback."""

    def variance(self, returns: pd.DataFrame) -> pd.DataFrame:
        """Forecast daily variance of the next day's log return, same shape as ``returns``."""
        ...


class VolatilityModel(Protocol):
    name: str
    version: str

    def fit(self, returns: pd.DataFrame) -> FittedModel: ...


@dataclass(frozen=True)
class Recursion:
    """Variance recursion ``h_{t+1} = omega + alpha r_t^2 + beta h_t`` (EWMA and GARCH(1,1) are both this).
    """

    omega: float
    alpha: float
    beta: float

    def run(self, returns: pd.Series) -> pd.Series:
        observed = returns.dropna()
        squares = (observed**2).to_numpy()
        out = squares.copy()
        h = squares[:20].mean() if len(squares) else 0.0  # start value from the first month (warm-up only)
        for i, square in enumerate(squares):
            h = self.omega + self.alpha * square + self.beta * h
            out[i] = h
        return pd.Series(out, index=observed.index).reindex(returns.index)


@dataclass(frozen=True)
class RecursionModel:
    """Fitted model that is one recursion per ticker."""

    recursions: dict[str, Recursion]
    fallbacks: frozenset[str] = field(default_factory=frozenset)

    def variance(self, returns: pd.DataFrame) -> pd.DataFrame:
        return pd.DataFrame(
            {t: self.recursions[t].run(returns[t]) for t in returns.columns}, index=returns.index
        )
