"""Reads ``model_config.toml``, the one place where modelling choices live."""

import tomllib
from functools import cache
from pathlib import Path

CONFIG_PATH = Path(__file__).with_name("model_config.toml")


@cache
def load(path: Path = CONFIG_PATH) -> dict:
    with path.open("rb") as handle:
        return tomllib.load(handle)
