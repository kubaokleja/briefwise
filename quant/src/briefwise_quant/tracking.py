"""Records an evaluation run in MLflow (local SQLite file, ADR 0046). Optional: needs the ``research``
group.

    uv run --group research python -m briefwise_quant.evaluate --track
    uv run --group research mlflow ui --backend-store-uri sqlite:///mlflow.db

MLflow is an experiment log: per run the parameters, the metrics, the data hash and the code version, so
that two results can be compared later and a number can be traced to what produced it.
"""

import subprocess
from pathlib import Path

TRACKING_URI = f"sqlite:///{(Path(__file__).resolve().parents[2] / 'mlflow.db').as_posix()}"
EXPERIMENT = "volatility-walk-forward"


def code_version() -> str:
    done = subprocess.run(
        ["git", "describe", "--always", "--dirty"], capture_output=True, text=True, cwd=Path(__file__).parent
    )
    return done.stdout.strip() or "unknown"


def log_report(report: dict, parameters: dict, tracking_uri: str = TRACKING_URI) -> None:
    import mlflow  # not installed for the daily batch

    mlflow.set_tracking_uri(tracking_uri)
    mlflow.set_experiment(EXPERIMENT)
    for name, model in report["models"].items():
        with mlflow.start_run(run_name=name):
            mlflow.set_tags(
                {"data_sha256": report["data_sha256"], "code_version": code_version(), "model": name}
            )
            mlflow.log_params(
                {"version": model["version"], **parameters.get(name, {}), **parameters["walkforward"]}
            )
            gate = model["var"][f"var_{parameters['var_gate']['level'] * 100:.0f}"]
            mlflow.log_metrics(
                {
                    "qlike": model["qlike"],
                    "mse_x1e8": model["mse_x1e8"],
                    "var_95_breach_rate": model["var"]["var_95"]["breach_rate"],
                    "var_99_breach_rate": model["var"]["var_99"]["breach_rate"],
                    "var_instruments_passing": gate["both_pass"],
                }
            )
