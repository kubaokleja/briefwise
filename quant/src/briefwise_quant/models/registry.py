"""The candidate models, simplest first. The order is the tie-break of the selection rule."""

from briefwise_quant.models.base import VolatilityModel
from briefwise_quant.models.ewma import EwmaModel
from briefwise_quant.models.garch import GarchModel
from briefwise_quant.models.lgbm import LightGbmModel

_MODELS = {"ewma": EwmaModel, "garch": GarchModel, "lightgbm": LightGbmModel}


def candidates() -> list[VolatilityModel]:
    return [factory() for factory in _MODELS.values()]


def create(name: str) -> VolatilityModel:
    if name not in _MODELS:
        raise ValueError(f"Unknown model '{name}', expected one of {', '.join(_MODELS)}")
    return _MODELS[name]()
