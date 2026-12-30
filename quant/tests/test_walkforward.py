import numpy as np
import pandas as pd
import pytest

from briefwise_quant import evaluate, walkforward
from briefwise_quant.models.ewma import EwmaModel, ewma_recursion
from briefwise_quant.models.garch import GarchModel


def test_ewma_recursion_by_hand():
    series = pd.Series([0.01, 0.03])

    result = ewma_recursion(0.9).run(series)

    start = (0.01**2 + 0.03**2) / 2
    first = 0.9 * start + 0.1 * 0.01**2
    assert result.tolist() == pytest.approx([first, 0.9 * first + 0.1 * 0.03**2])


def test_splits_cover_each_origin_once_and_never_the_last_day():
    blocks = list(walkforward.splits(100, first_origin=50, refit_every=21))

    assert blocks == [(50, 70), (71, 91), (92, 98)]


def test_evaluate_reports_per_instrument_and_pooled(returns, tmp_path):
    report = evaluate.evaluate(returns, [EwmaModel(), GarchModel()], first_origin=320, refit_every=50)
    report = {"horizon_days": 1, "instruments": 3, "data_sha256": "0" * 64, **report}

    evaluate.write(report, tmp_path)

    assert set(report["models"]["ewma"]["per_instrument"]) == {"SPY", "AAA", "BBB"}
    assert report["test_period"]["days"] == 279
    assert "| ewma |" in (tmp_path / "latest.md").read_text(encoding="utf-8")


def fake(qlike: float, gate: bool = True) -> dict:
    return {"qlike": qlike, "var_gate_passed": gate}


@pytest.mark.parametrize(
    ("garch", "lightgbm", "gap", "selected"),
    [
        (fake(-7.2), fake(-7.3), 0.1, "lightgbm"),  # each step is a real improvement
        (fake(-7.2), fake(-7.3), 0.0, "ewma"),  # differences that could be luck: the simplest stays
        (fake(-7.2, gate=False), fake(-6.0), 0.1, "ewma"),  # a failed VaR gate disqualifies
        (fake(-7.2), fake(-7.1), 0.1, "garch"),  # worse than the champion
    ],
)
def test_a_more_complex_model_must_earn_its_place(garch, lightgbm, gap, selected):
    report = {"models": {"ewma": fake(-7.0), "garch": garch, "lightgbm": lightgbm}}
    rng = np.random.default_rng(0)
    noise = pd.Series(rng.normal(scale=0.01, size=300))
    daily = {
        "ewma": noise,
        "garch": noise - gap + rng.normal(scale=0.01, size=300),
        "lightgbm": noise - 2 * gap + rng.normal(scale=0.01, size=300),
    }

    assert evaluate.select(report, daily) == selected
