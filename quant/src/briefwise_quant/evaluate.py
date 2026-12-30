"""Run the walk-forward comparison and write the results to ``evals/results/quant/``.

uv run python -m briefwise_quant.evaluate
"""

import argparse
import json
import sys
from pathlib import Path

import pandas as pd

from briefwise_quant import metrics, walkforward
from briefwise_quant.models.base import VolatilityModel
from briefwise_quant.models.ewma import EwmaModel
from briefwise_quant.returns import DEFAULT_PRICES, data_hash, load_prices, log_returns
from briefwise_quant.target import HORIZON_DAYS

DEFAULT_OUT = Path(__file__).resolve().parents[3] / "evals" / "results" / "quant"


def models() -> list[VolatilityModel]:
    """Simplest first: the order is the tie-break of the selection rule."""
    return [EwmaModel()]


def score(predictions: pd.DataFrame) -> pd.DataFrame:
    """Mean QLIKE and MSE per ticker."""
    realised = predictions["ret"] ** 2
    losses = pd.DataFrame(
        {
            "qlike": metrics.qlike(predictions["variance"], realised),
            "mse": metrics.mse(predictions["variance"], realised),
        }
    )
    return losses.groupby(level="ticker").mean()


def evaluate(returns: pd.DataFrame, candidates: list[VolatilityModel], **walk) -> dict:
    report: dict = {"models": {}}
    for model in candidates:
        predictions = walkforward.run(model, returns, **walk)
        per_ticker = score(predictions)
        dates = predictions.index.get_level_values("date")
        report.setdefault(
            "test_period",
            {
                "from": dates.min().date().isoformat(),
                "to": dates.max().date().isoformat(),
                "days": int(dates.nunique()),
            },
        )
        report["models"][model.name] = {
            "version": model.version,
            "qlike": round(float(per_ticker["qlike"].mean()), 5),
            "mse_x1e8": round(float(per_ticker["mse"].mean() * 1e8), 4),
            "fallback_forecasts": int(predictions["fallback"].sum()),
            "per_instrument": {
                ticker: {"qlike": round(float(row.qlike), 5), "mse_x1e8": round(float(row.mse * 1e8), 4)}
                for ticker, row in per_ticker.iterrows()
            },
        }
    return report


def markdown(report: dict) -> str:
    period = report["test_period"]
    names = list(report["models"])
    lines = [
        "# Volatility forecast: walk-forward results",
        "",
        f"Test period {period['from']} to {period['to']} ({period['days']} days), "
        f"{report['instruments']} instruments, horizon {report['horizon_days']} day. "
        f"Data SHA-256 `{report['data_sha256'][:16]}`.",
        "",
        "Lower is better for both. QLIKE values are negative by construction; compare differences.",
        "",
        "## Pooled (mean over instruments)",
        "",
        "| Model | Version | QLIKE | MSE x1e8 | Fallback forecasts |",
        "|---|---|---|---|---|",
    ]
    for name in names:
        m = report["models"][name]
        lines.append(
            f"| {name} | {m['version']} | {m['qlike']:.4f} | {m['mse_x1e8']:.3f} "
            f"| {m['fallback_forecasts']} |"
        )
    header = [f"{n} QLIKE" for n in names] + [f"{n} MSE x1e8" for n in names]
    lines += [
        "",
        "## Per instrument",
        "",
        "| Ticker | " + " | ".join(header) + " |",
        "|---" * (len(header) + 1) + "|",
    ]
    for ticker in report["models"][names[0]]["per_instrument"]:
        rows = [report["models"][n]["per_instrument"][ticker] for n in names]
        cells = [f"{r['qlike']:.3f}" for r in rows] + [f"{r['mse_x1e8']:.1f}" for r in rows]
        lines.append(f"| {ticker} | " + " | ".join(cells) + " |")
    return "\n".join(lines) + "\n"


def write(report: dict, out_dir: Path) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "latest.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8", newline="\n")
    (out_dir / "latest.md").write_text(markdown(report), encoding="utf-8", newline="\n")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--prices", type=Path, default=DEFAULT_PRICES)
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT)
    args = parser.parse_args(argv)
    prices = load_prices(args.prices)
    report = evaluate(log_returns(prices), models())
    report = {
        "horizon_days": HORIZON_DAYS,
        "instruments": prices.shape[1],
        "data_sha256": data_hash(prices),
        **report,
    }
    write(report, args.out)
    print(markdown(report).split("## Per instrument")[0])
    return 0


if __name__ == "__main__":
    sys.exit(main())
