"""The leakage check: does anything computed for the past change when the future changes?

Leakage means information from the future reaching a forecast. It makes a backtest look good and the live
model disappoint. The check is mechanical: replace all returns from day ``cut`` on with noise, compute again,
and require every output dated before ``cut`` to be what it was (up to rounding).
"""

from collections.abc import Callable

import numpy as np
import pandas as pd


class LeakageError(AssertionError):
    """An output dated before the cut depends on data from the cut onwards."""


def assert_no_future_dependency(
    compute: Callable[[pd.DataFrame], pd.DataFrame],
    returns: pd.DataFrame,
    cut: int,
    dated_by_target: bool = False,
    seed: int = 0,
) -> None:
    """``compute`` maps returns to a frame whose first index level is the date.

    A row dated d may normally use data up to d. A forecast dated by the day it is *for* may use data before d
    only: pass ``dated_by_target=True`` so that the row dated at the cut is compared too. Without that a model
    that peeks at the outcome itself would pass.
    """
    rng = np.random.default_rng(seed)
    tampered = returns.copy()
    noise = rng.normal(size=tampered.iloc[cut:].shape) * returns.std().to_numpy() * 5
    tampered.iloc[cut:] = noise
    boundary = returns.index[cut]

    before = compute(returns)
    dates = before.index.get_level_values(0)
    past = before[dates <= boundary if dated_by_target else dates < boundary]
    if past.empty:
        raise ValueError("Nothing is computed before the cut, so the check would prove nothing")
    after = compute(tampered).reindex(past.index)

    same = np.isclose(past.to_numpy(float), after.to_numpy(float), rtol=1e-9, atol=1e-12, equal_nan=True)
    if not same.all():
        row, column = np.argwhere(~same)[0]
        name, at = past.columns[column], past.index[row]
        raise LeakageError(f"'{name}' at {at} changes when data from {boundary.date()} on changes")
