"""Leakage checks come first: no model result counts before these pass."""

import numpy as np
import pandas as pd
import pytest

from briefwise_quant import features, walkforward
from briefwise_quant.leakage import LeakageError, assert_no_future_dependency
from briefwise_quant.models.base import RecursionModel
from briefwise_quant.models.ewma import EwmaModel, ewma_variance
from briefwise_quant.models.garch import GarchModel
from briefwise_quant.models.lgbm import LightGbmModel

SMALL_GBM = LightGbmModel(rounds=30, min_data_in_leaf=20, calibration_days=260)
CUT = 450  # in the middle of a refit block; on a block edge the harness's own truncation would hide a leak


def forecasts(model):
    return lambda returns: walkforward.run(model, returns, first_origin=330, refit_every=50)[["variance"]]


# --- the check catches leaks: these inputs are leaky on purpose and the check must fail on them -------------


def test_a_feature_using_tomorrows_return_is_caught(returns):
    def leaky_feature(r: pd.DataFrame) -> pd.DataFrame:
        return r.shift(-1) ** 2  # r_{t+1}: the very thing to be forecast

    with pytest.raises(LeakageError, match="changes when data from"):
        assert_no_future_dependency(leaky_feature, returns, CUT)


def test_scaling_with_full_sample_statistics_is_caught(returns):
    with pytest.raises(LeakageError):
        assert_no_future_dependency(lambda r: r / r.std(), returns, CUT)


def test_a_model_that_peeks_is_caught_through_the_whole_walk_forward(returns):
    class Peeking(EwmaModel):
        def fit(self, history):
            honest = super().fit(history)

            class Leaky(RecursionModel):
                def variance(self, r):
                    return (r.shift(-1) ** 2).fillna(1e-4)

            return Leaky(honest.recursions)

    with pytest.raises(LeakageError):
        assert_no_future_dependency(forecasts(Peeking()), returns, CUT, dated_by_target=True)


def test_a_check_that_compares_nothing_is_an_error(returns):
    with pytest.raises(ValueError):
        assert_no_future_dependency(lambda r: r, returns, 0)


# --- and the real code passes it ----------------------------------------------------------------------------


def test_features_use_no_future(returns):
    assert_no_future_dependency(features.build_features, returns, CUT)


def test_ewma_variance_uses_no_future(returns):
    assert_no_future_dependency(ewma_variance, returns, CUT)


def test_walk_forward_forecasts_use_no_future(returns):
    assert_no_future_dependency(forecasts(EwmaModel()), returns, CUT, dated_by_target=True)


@pytest.mark.parametrize("model", [EwmaModel(), GarchModel(), SMALL_GBM], ids=lambda m: m.name)
def test_variance_and_var_use_no_future(returns, model):
    def var_columns(r):
        return walkforward.run(model, r, first_origin=400, refit_every=50)[["variance", "var_95", "var_99"]]

    assert_no_future_dependency(var_columns, returns, CUT, dated_by_target=True)


def test_the_gbm_calibration_residuals_come_from_a_model_that_has_not_seen_later_days(returns):
    # The held-out tail starts at position 339; the cut lies inside it.
    assert_no_future_dependency(lambda r: SMALL_GBM.fit(r).residuals(r), returns, 500)


class Spy(EwmaModel):
    seen: list = []

    def fit(self, returns):
        Spy.seen.append(returns.index[-1])
        return super().fit(returns)


def test_a_fit_never_sees_the_days_it_forecasts(returns):
    Spy.seen = []

    predictions = walkforward.run(Spy(), returns, first_origin=500, refit_every=30)

    dates = predictions.index.get_level_values("date").unique()
    for block, fitted_until in enumerate(Spy.seen):
        assert fitted_until < dates[block * 30]
    assert dates[0] == returns.index[501]
    assert dates[-1] == returns.index[-1]
    assert np.all(np.diff(dates.to_numpy()).astype(int) > 0)
