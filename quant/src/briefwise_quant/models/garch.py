"""GARCH(1,1), or GJR-GARCH when configured, per instrument (ADR 0045).

``h_{t+1} = omega + alpha * r_t^2 + beta * h_t``. Unlike EWMA the three parameters are estimated from the
data, and because ``alpha + beta < 1`` the forecast is pulled back towards a long-run level after a shock.
``arch`` only estimates the parameters; the forecast recursion is our own, so it is causal by construction.
"""

from dataclasses import dataclass

import numpy as np
import pandas as pd

from briefwise_quant import config
from briefwise_quant.models.base import Recursion, RecursionModel
from briefwise_quant.models.ewma import ewma_recursion

SCALE = 100.0  # arch estimates more reliably on percent returns
SETTINGS = config.load()["garch"]


def estimate(
    returns: pd.Series,
    asymmetric: bool = SETTINGS["asymmetric"],
    distribution: str = SETTINGS["distribution"],
) -> Recursion | None:
    """Maximum likelihood with a zero mean; None when the estimate is unusable."""
    from arch import arch_model

    data = returns.dropna() * SCALE
    model = arch_model(
        data, mean="Zero", vol="GARCH", p=1, o=int(asymmetric), q=1, dist=distribution, rescale=False
    )
    result = model.fit(disp="off", show_warning=False)
    omega, alpha, beta = (float(result.params[k]) for k in ("omega", "alpha[1]", "beta[1]"))
    gamma = float(result.params["gamma[1]"]) if asymmetric else 0.0
    usable = (
        result.convergence_flag == 0
        and np.isfinite([omega, alpha, beta, gamma]).all()
        and alpha + gamma / 2 + beta < 1  # stationary: shocks die out
    )
    return Recursion(omega / SCALE**2, alpha, beta, gamma) if usable else None


@dataclass(frozen=True)
class GarchModel:
    asymmetric: bool = SETTINGS["asymmetric"]
    distribution: str = SETTINGS["distribution"]
    name: str = "garch"

    @property
    def version(self) -> str:
        kind = "gjr11" if self.asymmetric else "garch11"
        return f"1-{kind}-zero-mean-{self.distribution}"

    def fit(self, returns: pd.DataFrame) -> RecursionModel:
        recursions, fallbacks = {}, set()
        for ticker in returns.columns:
            recursion = estimate(returns[ticker], self.asymmetric, self.distribution)
            if recursion is None:
                fallbacks.add(ticker)
                recursion = ewma_recursion()
            recursions[ticker] = recursion
        return RecursionModel(recursions, frozenset(fallbacks))
