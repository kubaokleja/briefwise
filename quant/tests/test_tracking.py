import sys
from unittest.mock import MagicMock

from briefwise_quant import tracking


def test_one_run_per_model_with_data_hash_and_code_version(monkeypatch):
    mlflow = MagicMock()
    monkeypatch.setitem(sys.modules, "mlflow", mlflow)  # the real one is only in the research group
    model = {
        "version": "1",
        "qlike": -7.0,
        "mse_x1e8": 1.0,
        "var": {f"var_{level}": {"breach_rate": 0.05, "both_pass": 3} for level in (95, 99)},
    }
    report = {"data_sha256": "abc", "models": {"ewma": model, "garch": model}}

    tracking.log_report(report, {"walkforward": {"refit_every": 21}, "var_gate": {"level": 0.95}})

    assert mlflow.start_run.call_count == 2
    tags = mlflow.set_tags.call_args.args[0]
    assert tags["data_sha256"] == "abc" and tags["code_version"]
    assert mlflow.log_metrics.call_args.args[0]["var_instruments_passing"] == 3
