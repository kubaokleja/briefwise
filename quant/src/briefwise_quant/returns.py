"""Prices and log returns.

Return unit used everywhere in this package: the **daily log return** ``ln(p_t / p_{t-1})`` as a decimal
(0.01 = 1%). Frames are wide: one row per trading day, one column per ticker.
"""

import hashlib
from pathlib import Path

import numpy as np
import pandas as pd

DEFAULT_PRICES = Path(__file__).resolve().parents[3] / "data" / "prices"


def load_prices(price_dir: Path = DEFAULT_PRICES) -> pd.DataFrame:
    """Adjusted closes from the committed CSV snapshot (ADR 0004), wide, indexed by date."""
    files = sorted(Path(price_dir).glob("*.csv"))
    if not files:
        raise FileNotFoundError(f"No price files in {price_dir}")
    columns = {f.stem: pd.read_csv(f, index_col="date", parse_dates=["date"])["close"] for f in files}
    return pd.DataFrame(columns).sort_index()


def log_returns(prices: pd.DataFrame) -> pd.DataFrame:
    """Daily log returns. A missing price stays missing (no forward fill: that would invent zero returns).
    """
    if (prices <= 0).any().any():
        raise ValueError("Prices must be positive")
    returns = np.log(prices).diff()
    return returns.iloc[1:]


def data_hash(prices: pd.DataFrame) -> str:
    """SHA-256 over dates, tickers and values, so a results file says which data produced it."""
    text = prices.sort_index(axis=1).to_csv(float_format="%.6f", lineterminator="\n", date_format="%Y-%m-%d")
    return hashlib.sha256(text.encode()).hexdigest()
