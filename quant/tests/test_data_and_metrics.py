import math

import numpy as np
import pandas as pd
import pytest

from briefwise_quant import metrics
from briefwise_quant.returns import data_hash, load_prices, log_returns
from briefwise_quant.target import next_day_squared_return


def test_log_returns():
    prices = pd.DataFrame({"AAA": [100.0, 110.0, 99.0]}, index=pd.bdate_range("2025-01-02", periods=3))

    result = log_returns(prices)

    assert result["AAA"].tolist() == pytest.approx([math.log(1.1), math.log(0.9)])


def test_non_positive_price_is_rejected():
    with pytest.raises(ValueError):
        log_returns(pd.DataFrame({"AAA": [1.0, 0.0]}))


def test_target_is_the_next_days_squared_return():
    returns = pd.DataFrame({"AAA": [0.01, -0.02, 0.03]})

    target = next_day_squared_return(returns)

    assert target["AAA"].iloc[:2].tolist() == pytest.approx([0.0004, 0.0009])
    assert np.isnan(target["AAA"].iloc[2])


def test_load_prices_and_hash(tmp_path):
    (tmp_path / "BBB.csv").write_text("date,close,volume\n2025-01-02,10,1\n2025-01-03,11,1\n")
    (tmp_path / "AAA.csv").write_text("date,close,volume\n2025-01-02,20,1\n")

    prices = load_prices(tmp_path)

    assert list(prices.columns) == ["AAA", "BBB"]
    assert np.isnan(prices["AAA"].iloc[1])
    assert data_hash(prices) == data_hash(prices[["BBB", "AAA"]])
    assert data_hash(prices) != data_hash(prices * 2)


def test_losses_by_hand():
    h, r2 = pd.Series([0.0004]), pd.Series([0.0001])

    assert metrics.qlike(h, r2).iloc[0] == pytest.approx(math.log(0.0004) + 0.25)
    assert metrics.mse(h, r2).iloc[0] == pytest.approx(9e-8)


def test_qlike_is_lowest_at_the_true_variance():
    realised = pd.Series([0.0004] * 3)

    losses = metrics.qlike(pd.Series([0.0002, 0.0004, 0.0008]), realised)

    assert losses.idxmin() == 1
