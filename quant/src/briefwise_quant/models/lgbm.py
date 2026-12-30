"""Gradient boosting over all instruments at once (ADR 0046).

LightGBM builds many small decision trees, each correcting the error left by the previous ones. It does not
predict the variance itself but **how much tomorrow's variance differs from the EWMA forecast**: the target
is ``r_{t+1}^2 / h_ewma``. So one model serves a bond ETF and NVDA alike, and predicting 1 everywhere gives
back EWMA.

With target "qlike-ratio" the training loss is the gamma deviance, which is the QLIKE used to judge the
model.
"""

from dataclasses import dataclass

import numpy as np
import pandas as pd

from briefwise_quant import config
from briefwise_quant.features import FEATURE_NAMES, build_features
from briefwise_quant.models.base import standardised_residuals
from briefwise_quant.models.ewma import ewma_variance
from briefwise_quant.target import next_day_squared_return

SETTINGS = config.load()["lightgbm"]
TARGETS = ("qlike-ratio", "log-vol")
LOG_OFFSET = 1e-3  # keeps the logarithm finite on a day without a price change
LABEL_FLOOR = 1e-6  # the gamma loss needs labels above 0; a day without a price change would give exactly 0


@dataclass(frozen=True)
class Booster:
    trees: object
    target: str
    correction: float  # undoes the bias of averaging logarithms (only for "log-vol")

    def ratio(self, features: pd.DataFrame) -> np.ndarray:
        prediction = self.trees.predict(features[list(FEATURE_NAMES)])
        return prediction if self.target == "qlike-ratio" else np.exp(prediction) * self.correction


@dataclass(frozen=True)
class FittedLightGbm:
    booster: Booster
    calibration: pd.DataFrame
    fallbacks: frozenset[str] = frozenset()

    def variance(self, returns: pd.DataFrame) -> pd.DataFrame:
        return _variance(self.booster, returns)

    def residuals(self, returns: pd.DataFrame) -> pd.DataFrame:
        """Residuals of days the calibration model had not seen. In-sample residuals of a boosted model are
        too small, which would make the VaR too optimistic.
        """
        return self.calibration

    def importance(self) -> dict[str, float]:
        gain = self.booster.trees.feature_importance(importance_type="gain")
        return {name: float(value) for name, value in zip(FEATURE_NAMES, gain / gain.sum(), strict=True)}


def _variance(booster: Booster, returns: pd.DataFrame) -> pd.DataFrame:
    features = build_features(returns)
    ratio = pd.Series(booster.ratio(features), index=features.index).unstack("ticker")
    ratio = ratio.reindex(index=returns.index, columns=returns.columns)
    return ewma_variance(returns) * ratio


@dataclass(frozen=True)
class LightGbmModel:
    target: str = SETTINGS["target"]
    num_leaves: int = SETTINGS["num_leaves"]
    learning_rate: float = SETTINGS["learning_rate"]
    rounds: int = SETTINGS["rounds"]
    min_data_in_leaf: int = SETTINGS["min_data_in_leaf"]
    feature_fraction: float = SETTINGS["feature_fraction"]
    seed: int = SETTINGS["seed"]
    calibration_days: int = SETTINGS["calibration_days"]
    name: str = "lightgbm"

    @property
    def version(self) -> str:
        return f"1-{self.target}-l{self.num_leaves}-r{self.rounds}"

    def fit(self, returns: pd.DataFrame) -> FittedLightGbm:
        if self.target not in TARGETS:
            raise ValueError(f"Unknown LightGBM target: {self.target}")
        features = build_features(returns)
        ratio = next_day_squared_return(returns) / ewma_variance(returns)
        labels = ratio.stack(future_stack=True).reindex(features.index)
        known = labels.notna()  # the last day of the history has no outcome yet
        features, labels = features[known], labels[known]

        # 1. A model that stops before the last `calibration_days` provides honest residuals for the VaR.
        split = returns.index[-self.calibration_days - 1]
        earlier = features.index.get_level_values("date") < split
        holdout = self._train(features[earlier], labels[earlier])
        residuals = standardised_residuals(returns, _variance(holdout, returns), skip=0)
        # 2. The forecasting model uses everything.
        return FittedLightGbm(self._train(features, labels), residuals.iloc[-self.calibration_days :])

    def _train(self, features: pd.DataFrame, labels: pd.Series) -> Booster:
        import lightgbm

        log_target = self.target == "log-vol"
        y = np.log(labels + LOG_OFFSET) if log_target else labels.clip(lower=LABEL_FLOOR)
        parameters = {
            "objective": "regression" if log_target else "gamma",
            "num_leaves": self.num_leaves,
            "learning_rate": self.learning_rate,
            "min_data_in_leaf": self.min_data_in_leaf,
            "feature_fraction": self.feature_fraction,
            "seed": self.seed,
            "deterministic": True,
            "force_row_wise": True,
            "num_threads": 1,
            "verbosity": -1,
        }
        data = lightgbm.Dataset(features[list(FEATURE_NAMES)], label=y.to_numpy())
        trees = lightgbm.train(parameters, data, num_boost_round=self.rounds)
        correction = 1.0
        if log_target:
            fitted = np.exp(trees.predict(features[list(FEATURE_NAMES)]))
            correction = float(np.mean(labels.to_numpy() / fitted))
        return Booster(trees, self.target, correction)
