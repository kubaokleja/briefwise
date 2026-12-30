"""Features for the gradient boosting model. Every feature of day t uses returns up to and including t.

All level information is expressed **relative to the EWMA forecast** of the same day, so one model can be
pooled across instruments with very different volatility (a bond ETF and NVDA).
"""

import numpy as np
import pandas as pd

from briefwise_quant.models.ewma import ewma_variance

MARKET = "SPY"
WINDOWS = (1, 5, 22, 66)
FEATURE_NAMES = (
    "log_ewma",
    "rv_ratio_1",
    "rv_ratio_5",
    "rv_ratio_22",
    "rv_ratio_66",
    "ret_1",
    "ret_5",
    "abs_ret_5",
    "mkt_log_ewma",
    "mkt_rv_ratio_5",
    "mkt_rv_ratio_22",
    "mkt_ret_5",
)


def build_features(returns: pd.DataFrame) -> pd.DataFrame:
    """Long frame indexed by (date, ticker). Rows without a full longest window are dropped."""
    if MARKET not in returns.columns:
        raise ValueError(f"The market factor {MARKET} is missing from the returns")
    base = ewma_variance(returns)
    safe = base.where(base > 0)
    squares = returns**2
    root = np.sqrt(safe)

    wide = {"log_ewma": np.log(safe)}
    for window in WINDOWS:
        wide[f"rv_ratio_{window}"] = squares.rolling(window).mean() / safe
    wide["ret_1"] = returns / root
    wide["ret_5"] = returns.rolling(5).sum() / root
    wide["abs_ret_5"] = returns.abs().rolling(5).mean() / root  # less driven by one outlier than the squares

    market = {
        "mkt_log_ewma": wide["log_ewma"][MARKET],
        "mkt_rv_ratio_5": wide["rv_ratio_5"][MARKET],
        "mkt_rv_ratio_22": wide["rv_ratio_22"][MARKET],
        "mkt_ret_5": wide["ret_5"][MARKET],
    }
    for name, series in market.items():
        wide[name] = pd.DataFrame({ticker: series for ticker in returns.columns})

    long = pd.concat({name: frame.stack(future_stack=True) for name, frame in wide.items()}, axis=1)
    long.index.names = ["date", "ticker"]
    return long[list(FEATURE_NAMES)].dropna()
