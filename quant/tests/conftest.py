import numpy as np
import pandas as pd
import pytest


@pytest.fixture
def returns() -> pd.DataFrame:
    """Synthetic daily log returns with volatility clustering, three instruments including the market."""
    rng = np.random.default_rng(7)
    index = pd.bdate_range("2023-01-02", periods=600)
    columns = {}
    for ticker, scale in (("SPY", 0.008), ("AAA", 0.015), ("BBB", 0.03)):
        h, values = scale**2, []
        for shock in rng.standard_normal(len(index)):
            r = np.sqrt(h) * shock
            values.append(r)
            h = 0.05 * scale**2 + 0.08 * r**2 + 0.87 * h
        columns[ticker] = values
    return pd.DataFrame(columns, index=index)
