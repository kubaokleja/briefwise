import math

import numpy as np
import pandas as pd
import pytest
from scipy import stats

from briefwise_quant import backtest, var, walkforward
from briefwise_quant.models import garch
from briefwise_quant.models.base import Recursion, standardised_residuals
from briefwise_quant.models.ewma import EwmaModel
from briefwise_quant.models.garch import GarchModel


def test_var_is_a_positive_loss_fraction():
    result = var.value_at_risk(pd.Series([0.0004]), -1.65)

    assert result.iloc[0] == pytest.approx(1 - math.exp(-1.65 * 0.02))
    assert var.loss(pd.Series([math.log(0.97)])).iloc[0] == pytest.approx(0.03)


def test_residuals_use_the_forecast_of_the_day_before():
    returns = pd.DataFrame({"AAA": [0.01, 0.02, -0.03]})
    variance = pd.DataFrame({"AAA": [0.0004, 0.0001, 0.0009]})

    result = standardised_residuals(returns, variance, skip=1)

    assert result["AAA"].tolist() == pytest.approx([1.0, -3.0])


def test_too_few_residuals_are_rejected():
    with pytest.raises(ValueError, match="AAA"):
        var.residual_quantiles(pd.DataFrame({"AAA": [0.1] * 100}))


@pytest.mark.parametrize("breaches", [0, 3, 13, 30, 250])
def test_kupiec_matches_the_binomial_likelihood_ratio(breaches):
    n, p = 250, 0.05
    ratio = stats.binom.logpmf(breaches, n, p) - stats.binom.logpmf(breaches, n, breaches / n)

    assert backtest.kupiec(n, breaches, p) == pytest.approx(stats.chi2.sf(-2 * ratio, 1), abs=1e-9)


def test_kupiec_accepts_the_expected_rate_and_rejects_triple():
    assert backtest.kupiec(400, 20, 0.05) == pytest.approx(1.0)
    assert backtest.kupiec(400, 60, 0.05) < 0.001


def test_christoffersen_by_hand():
    # transitions of 0 1 1 0 0 0 0 1: n00 = 3, n01 = 2, n10 = 1, n11 = 1
    series = np.array([0, 1, 1, 0, 0, 0, 0, 1])
    overall, calm, after = 3 / 7, 2 / 5, 1 / 2
    ll_null = 4 * math.log(1 - overall) + 3 * math.log(overall)
    ll_alt = 3 * math.log(1 - calm) + 2 * math.log(calm) + math.log(1 - after) + math.log(after)

    assert backtest.christoffersen(series) == pytest.approx(stats.chi2.sf(-2 * (ll_null - ll_alt), 1))


def test_christoffersen_rejects_clusters_and_accepts_isolated_breaches():
    clustered = np.zeros(500, dtype=bool)
    clustered[100:125] = True
    isolated = np.zeros(500, dtype=bool)
    isolated[::20] = True

    assert backtest.christoffersen(clustered) < 0.001
    assert backtest.christoffersen(isolated) > 0.05
    assert backtest.christoffersen(np.zeros(100, dtype=bool)) == 1.0


def test_backtest_passes_a_correct_var():
    breaches = np.zeros(1000, dtype=bool)
    breaches[::21] = True  # isolated breaches
    breaches[[1, 22, 43]] = True  # and about as many back to back as chance would give

    result = backtest.backtest(breaches, 0.95)

    assert (result.breaches, result.rate) == (51, 0.051)
    assert result.passed()


def simulated_garch(days: int, alpha: float, beta: float) -> pd.DataFrame:
    rng = np.random.default_rng(11)
    long_run = 0.015**2
    h, values = long_run, []
    for shock in rng.standard_normal(days):
        r = np.sqrt(h) * shock
        values.append(r)
        h = (1 - alpha - beta) * long_run + alpha * r**2 + beta * h
    return pd.DataFrame({"AAA": values}, index=pd.bdate_range("2015-01-02", periods=days))


def test_garch_recovers_the_parameters_that_generated_the_data_and_is_causal():
    returns = simulated_garch(3000, alpha=0.08, beta=0.9)

    fitted = GarchModel().fit(returns)
    recursion = fitted.recursions["AAA"]

    assert recursion.alpha == pytest.approx(0.08, abs=0.03)
    assert recursion.beta == pytest.approx(0.9, abs=0.04)
    full = fitted.variance(returns)
    pd.testing.assert_frame_equal(full.iloc[:250], fitted.variance(returns.iloc[:250]))


def test_garch_falls_back_to_ewma_and_says_so(returns, monkeypatch):
    monkeypatch.setattr(garch, "estimate", lambda *args: None)

    fitted = GarchModel().fit(returns)

    assert fitted.fallbacks == {"SPY", "AAA", "BBB"}
    pd.testing.assert_frame_equal(fitted.variance(returns), EwmaModel().fit(returns).variance(returns))


def test_walkforward_adds_var_above_zero_and_99_above_95(returns):
    predictions = walkforward.run(EwmaModel(), returns, first_origin=580, refit_every=10)

    assert (predictions["var_95"] > 0).all()
    assert (predictions["var_99"] >= predictions["var_95"]).all()


def test_gjr_recursion_reacts_more_to_a_fall():
    returns = pd.Series([0.01] * 20 + [-0.03])
    mirrored = pd.Series([0.01] * 20 + [0.03])
    recursion = Recursion(omega=0.0, alpha=0.05, beta=0.9, gamma=0.1)

    assert recursion.run(returns).iloc[-1] - recursion.run(mirrored).iloc[-1] == pytest.approx(0.1 * 0.03**2)


def test_normal_var_method_and_unknown_method():
    residuals = pd.DataFrame({"AAA": [0.0] * 10})

    assert var.residual_quantiles(residuals, (0.95,), "normal")[0.95]["AAA"] == pytest.approx(-1.6449, 1e-4)
    with pytest.raises(ValueError, match="Unknown"):
        var.residual_quantiles(residuals, (0.95,), "magic")
