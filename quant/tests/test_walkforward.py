import pandas as pd
import pytest

from briefwise_quant import walkforward
from briefwise_quant.models.ewma import ewma_recursion


def test_ewma_recursion_by_hand():
    series = pd.Series([0.01, 0.03])

    result = ewma_recursion(0.9).run(series)

    start = (0.01**2 + 0.03**2) / 2
    first = 0.9 * start + 0.1 * 0.01**2
    assert result.tolist() == pytest.approx([first, 0.9 * first + 0.1 * 0.03**2])


def test_splits_cover_each_origin_once_and_never_the_last_day():
    blocks = list(walkforward.splits(100, first_origin=50, refit_every=21))

    assert blocks == [(50, 70), (71, 91), (92, 98)]
