import numpy as np
import pandas as pd
import pytest

from briefwise_quant.compare import diebold_mariano


def test_identical_losses_are_a_tie():
    losses = pd.Series(np.random.default_rng(0).normal(size=200))

    assert diebold_mariano(losses, losses) == 1.0


def test_a_consistent_improvement_is_significant_and_noise_is_not():
    rng = np.random.default_rng(1)
    baseline = pd.Series(rng.normal(size=500))
    noise = pd.Series(rng.normal(scale=0.5, size=500))
    noise -= noise.mean()

    assert diebold_mariano(baseline - 0.2 + noise, baseline) < 0.001
    assert diebold_mariano(baseline + noise, baseline) == pytest.approx(1.0, abs=1e-6)


def test_too_few_days_are_rejected():
    with pytest.raises(ValueError):
        diebold_mariano(pd.Series([1.0]), pd.Series([2.0]))
