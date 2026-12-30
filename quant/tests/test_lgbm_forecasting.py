import math
from datetime import date

import numpy as np
import pandas as pd
import pytest

from briefwise_quant import config
from briefwise_quant.forecasting import forecast
from briefwise_quant.models import registry
from briefwise_quant.models.ewma import EwmaModel
from briefwise_quant.models.lgbm import LightGbmModel

SMALL = LightGbmModel(rounds=30, min_data_in_leaf=20, calibration_days=260)


@pytest.mark.parametrize("target", ["qlike-ratio", "log-vol"])
def test_lightgbm_forecasts_a_positive_variance_of_a_plausible_size(returns, target):
    model = LightGbmModel(target=target, rounds=30, min_data_in_leaf=20, calibration_days=260)

    fitted = model.fit(returns)
    variance = fitted.variance(returns).iloc[100:]

    assert (variance > 0).all().all()
    realised = (returns.iloc[100:] ** 2).mean()
    assert (variance.mean() / realised).between(0.3, 3).all()
    assert sum(fitted.importance().values()) == pytest.approx(1.0)
    assert fitted.residuals(returns).count().min() == 260


@pytest.mark.parametrize("target", ["qlike-ratio", "log-vol"])
def test_days_without_a_price_change_are_fine(returns, target):
    flat = returns.copy()
    flat.iloc[::40] = 0.0  # real closes do repeat; both losses take a logarithm

    model = LightGbmModel(target=target, rounds=10, min_data_in_leaf=20, calibration_days=260)

    assert (model.fit(flat).variance(flat).iloc[100:] > 0).all().all()


def test_lightgbm_is_deterministic(returns):
    pd.testing.assert_frame_equal(SMALL.fit(returns).variance(returns), SMALL.fit(returns).variance(returns))


def test_unknown_target_and_model_are_rejected(returns):
    with pytest.raises(ValueError, match="target"):
        LightGbmModel(target="magic").fit(returns)
    with pytest.raises(ValueError, match="Unknown model"):
        registry.create("crystal-ball")


def prices_from(returns: pd.DataFrame) -> pd.DataFrame:
    return 100 * np.exp(returns.cumsum())


def test_forecast_gives_one_row_per_instrument_with_units_as_documented(returns):
    prices = prices_from(returns)

    result = forecast(prices, model=EwmaModel())

    assert [f.ticker for f in result] == ["SPY", "AAA", "BBB"]
    first = result[0]
    assert first.as_of == first.data_through == prices.index[-1].date()
    assert first.horizon_days == 1
    assert (first.model_name, first.model_version) == ("ewma", "1-lambda0.94+var-filtered")
    assert 0 < first.predicted_vol < 0.1
    assert 0 < first.var_95 < first.var_99 < 0.3
    assert first.var_95 == pytest.approx(1.65 * first.predicted_vol, rel=0.35)
    assert not math.isnan(first.var_99)


def test_forecast_ignores_prices_after_as_of_and_reports_stale_and_short_instruments(returns, caplog):
    prices = prices_from(returns)
    prices.iloc[-3:, prices.columns.get_loc("AAA")] = np.nan  # AAA stopped updating
    prices.iloc[:400, prices.columns.get_loc("BBB")] = np.nan  # BBB is too new
    as_of = prices.index[-2].date()

    result = {f.ticker: f for f in forecast(prices, as_of=as_of)}

    assert set(result) == {"SPY", "AAA"}
    assert "BBB" in caplog.text
    assert result["AAA"].data_through == prices.index[-4].date() < result["SPY"].data_through == as_of
    later = prices.copy()
    later.iloc[-1] *= 2
    assert forecast(later, as_of=as_of) == forecast(prices, as_of=as_of)


def test_forecast_runs_the_production_model_from_the_config(returns):
    result = forecast(prices_from(returns))

    assert {f.model_name for f in result} == {config.load()["selection"]["production"]}


def test_forecast_without_prices_fails():
    with pytest.raises(ValueError, match="No prices"):
        forecast(pd.DataFrame({"AAA": [1.0]}, index=pd.to_datetime(["2025-01-02"])), as_of=date(2024, 1, 1))
