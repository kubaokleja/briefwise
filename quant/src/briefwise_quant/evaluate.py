"""Run the walk-forward comparison and write the results to ``evals/results/quant/``.

uv run python -m briefwise_quant.evaluate                      # about five minutes, no network
uv run python -m briefwise_quant.evaluate --check              # also fail if the production model is wrong
uv run --group research python -m briefwise_quant.evaluate --track    # also record the run in MLflow
"""

import argparse
import json
import sys
from pathlib import Path

import pandas as pd

from briefwise_quant import backtest, compare, config, metrics, tracking, var, walkforward
from briefwise_quant.models import registry
from briefwise_quant.models.base import VolatilityModel
from briefwise_quant.returns import DEFAULT_PRICES, data_hash, load_prices, log_returns
from briefwise_quant.target import HORIZON_DAYS

GATE = config.load()["var_gate"]
SELECTION = config.load()["selection"]
BASELINE = "ewma"
DEFAULT_OUT = Path(__file__).resolve().parents[3] / "evals" / "results" / "quant"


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


def score_var(predictions: pd.DataFrame) -> dict:
    """Backtests per level: pooled breach rate and, per ticker, the two tests."""
    significance = GATE["significance"]
    result = {}
    for level in var.LEVELS:
        name = f"var_{level * 100:.0f}"
        breaches = var.loss(predictions["ret"]) > predictions[name]
        per_ticker = {
            ticker: backtest.backtest(series.to_numpy(), level)
            for ticker, series in breaches.groupby(level="ticker")
        }
        result[name] = {
            "breach_rate": round(float(breaches.mean()), 4),
            "kupiec_pass": sum(r.kupiec_p > significance for r in per_ticker.values()),
            "christoffersen_pass": sum(r.christoffersen_p > significance for r in per_ticker.values()),
            "both_pass": sum(r.passed(significance) for r in per_ticker.values()),
            "per_instrument": {
                t: {
                    "breaches": r.breaches,
                    "rate": round(r.rate, 4),
                    "kupiec_p": round(r.kupiec_p, 4),
                    "christoffersen_p": round(r.christoffersen_p, 4),
                }
                for t, r in per_ticker.items()
            },
        }
    return result


def var_gate(var_result: dict, instruments: int) -> bool:
    gating = var_result[f"var_{GATE['level'] * 100:.0f}"]
    return gating["both_pass"] >= GATE["pass_share"] * instruments


def against_baseline(report: dict, daily: dict[str, pd.Series]) -> None:
    """Every model next to EWMA: QLIKE difference, instruments improved, Diebold-Mariano p-value."""
    base = report["models"][BASELINE]
    for name, model in report["models"].items():
        if name == BASELINE:
            continue
        better = sum(
            row["qlike"] < base["per_instrument"][ticker]["qlike"]
            for ticker, row in model["per_instrument"].items()
        )
        model["vs_ewma"] = {
            "qlike_difference": round(model["qlike"] - base["qlike"], 5),
            "instruments_better": better,
            "dm_p_value": float(f"{compare.diebold_mariano(daily[name], daily[BASELINE]):.3g}"),
            # DESIGN 10: no worse than the baseline, and the VaR gate
            "passes_design_gate": model["qlike"] <= base["qlike"] and model["var_gate_passed"],
        }


def select(report: dict, daily: dict[str, pd.Series]) -> str:
    """The selection rule (ADR 0046): walk from the simplest model up.

    A more complex one takes over only if it has the lower QLIKE, the improvement is significant and it passes
    the VaR gate. A tie keeps the simpler one.
    """
    names = list(report["models"])
    champion = names[0]
    for name in names[1:]:
        challenger = report["models"][name]
        if (
            challenger["qlike"] < report["models"][champion]["qlike"]
            and challenger["var_gate_passed"]
            and compare.diebold_mariano(daily[name], daily[champion]) < SELECTION["dm_significance"]
        ):
            champion = name
    return champion


def evaluate(returns: pd.DataFrame, candidates: list[VolatilityModel], **walk) -> dict:
    report: dict = {"models": {}}
    daily: dict[str, pd.Series] = {}
    for model in candidates:
        predictions = walkforward.run(model, returns, **walk)
        per_ticker = score(predictions)
        daily[model.name] = compare.daily_qlike(predictions)
        var_result = score_var(predictions)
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
            "var": var_result,
            "var_gate_passed": var_gate(var_result, len(per_ticker)),
            "qlike": round(float(per_ticker["qlike"].mean()), 5),
            "mse_x1e8": round(float(per_ticker["mse"].mean() * 1e8), 4),
            "fallback_forecasts": int(predictions["fallback"].sum()),
            "per_instrument": {
                ticker: {"qlike": round(float(row.qlike), 5), "mse_x1e8": round(float(row.mse * 1e8), 4)}
                for ticker, row in per_ticker.iterrows()
            },
        }
    against_baseline(report, daily)
    report["selected_model"] = select(report, daily)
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
    lines += [
        "",
        "## Against the EWMA baseline",
        "",
        "Negative difference = better. p is the Diebold-Mariano test on daily mean QLIKE.",
        "",
        "| Model | QLIKE difference | Instruments better | p | No worse than EWMA and VaR gate passed |",
        "|---|---|---|---|---|",
    ]
    for name in names[1:]:
        v = report["models"][name]["vs_ewma"]
        passes = "yes" if v["passes_design_gate"] else "NO"
        lines.append(
            f"| {name} | {v['qlike_difference']:+.4f} | {v['instruments_better']} of {report['instruments']} "
            f"| {v['dm_p_value']:.2g} | {passes} |"
        )
    lines += [
        "",
        "## VaR backtests",
        "",
        f"Instruments passing each test at p > {GATE['significance']}, of {report['instruments']}. Gate: at "
        f"least {GATE['pass_share']:.0%} pass both at {GATE['level']:.0%}. A correct model still fails about "
        "one instrument in ten by chance.",
        "",
        "| Model | Level | Breach rate (expected) | Kupiec | Christoffersen | Both | Gate |",
        "|---|---|---|---|---|---|---|",
    ]
    for name in names:
        m = report["models"][name]
        for level in var.LEVELS:
            v = m["var"][f"var_{level * 100:.0f}"]
            verdict = "passed" if m["var_gate_passed"] else "FAILED"
            gate = verdict if level == GATE["level"] else "reported only"
            lines.append(
                f"| {name} | {level:.0%} | {v['breach_rate']:.2%} ({1 - level:.0%}) | {v['kupiec_pass']} "
                f"| {v['christoffersen_pass']} | {v['both_pass']} | {gate} |"
            )
    lines += [
        "",
        "## Selection (ADR 0046)",
        "",
        f"Selected: **{report['selected_model']}**. A more complex model must have a lower QLIKE than the "
        f"simpler one with p < {SELECTION['dm_significance']} and pass the VaR gate.",
    ]
    if "lightgbm_importance" in report:
        top = sorted(report["lightgbm_importance"].items(), key=lambda item: -item[1])[:5]
        lines += [
            "",
            "LightGBM, share of gain by feature: " + ", ".join(f"{n} {v:.0%}" for n, v in top) + ".",
        ]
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


def check(report: dict) -> list[str]:
    """Why the configured production model may not run; empty when it may."""
    production = SELECTION["production"]
    problems = []
    if report["selected_model"] != production:
        problems.append(f"the rule selects '{report['selected_model']}', the config runs '{production}'")
    model = report["models"][production]
    if not model["var_gate_passed"]:
        problems.append(f"'{production}' fails the VaR gate")
    if production != BASELINE and not model["vs_ewma"]["passes_design_gate"]:
        problems.append(f"'{production}' is worse than the {BASELINE} baseline")
    return problems


def parameters() -> dict:
    settings = config.load()
    return {
        "ewma": settings["ewma"],
        "garch": settings["garch"],
        "lightgbm": settings["lightgbm"],
        "walkforward": settings["walkforward"],
        "var_gate": settings["var_gate"],
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--prices", type=Path, default=DEFAULT_PRICES)
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT)
    parser.add_argument("--check", action="store_true", help="exit 1 if the production model is not allowed")
    parser.add_argument("--track", action="store_true", help="record the run in MLflow (research group)")
    args = parser.parse_args(argv)
    prices = load_prices(args.prices)
    returns = log_returns(prices)
    report = evaluate(returns, registry.candidates())
    report = {
        "horizon_days": HORIZON_DAYS,
        "instruments": prices.shape[1],
        "data_sha256": data_hash(prices),
        **report,
        "lightgbm_importance": {
            name: round(value, 4)
            for name, value in registry.create("lightgbm").fit(returns).importance().items()
        },
    }
    write(report, args.out)
    print(markdown(report).split("## Per instrument")[0])
    if args.track:
        tracking.log_report(report, parameters())
    problems = check(report)
    for problem in problems:
        print(f"CHECK: {problem}", file=sys.stderr)
    return 1 if args.check and problems else 0


if __name__ == "__main__":
    sys.exit(main())
