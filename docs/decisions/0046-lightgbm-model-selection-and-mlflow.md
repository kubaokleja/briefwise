# 0046. LightGBM setup, sentiment feature, model selection and MLflow

- Status: Proposed (the recommendation below is implemented; the user decides)
- Date: 2026-12-30

## Context

M3 slice 4 ([DESIGN 7.2](../DESIGN.md#72-morning-pipeline-and-risk-batch-m3), [10](../DESIGN.md#10-evaluation-strategy)).
Three candidates forecast next-day variance: EWMA, GARCH, LightGBM. Open: how LightGBM is set up, whether news
sentiment is a feature, which model runs in production, and how MLflow is used
([DESIGN 18](../DESIGN.md#18-open-questions)). Settings are in `quant/src/briefwise_quant/model_config.toml`.

## Options

**M1 LightGBM target**

| Option | Cost |
|---|---|
| **Ratio to EWMA, gamma loss = QLIKE (recommended, `target = "qlike-ratio"`)** | differs from the "log realised vol" sketched in PLANNING; can only correct EWMA |
| Log of the ratio, squared loss (`"log-vol"`) | log of one squared return is very noisy and needs a bias correction; not measured |
| Level of variance, no EWMA | trees cannot extrapolate to a calmer or wilder regime than seen; not implemented |

Hyperparameters are fixed up front (15 leaves, 300 rounds, learning rate 0.02, at least 500 rows per leaf), not
tuned. Tuning inside each training window is possible and would cost several times the run time.

**S1 which model runs**

| Option | Cost |
|---|---|
| **One model for all instruments; a more complex one must have lower QLIKE with Diebold-Mariano p < 0.05 and pass the VaR gate (recommended)** | ignores instruments where another model is better |
| Best model per instrument | 36 choices made on 749 noisy days each: mostly picks luck; three models to run |
| Lowest pooled QLIKE, no significance test | adopts complexity for differences that could be chance |

**F3 news sentiment as a feature**

| Option | Cost |
|---|---|
| **Leave it out (recommended)** | news, the thing that moves prices overnight, is invisible to the model |
| Separate model on the recent window | about two months of news: far too little to backtest |
| Wait for history | nothing now; revisit after at least a year of classified news |
| Backfill: classify the 1 year of company news in the Finnhub free tier | about 1.1 USD in batch, 2.1 USD at standard price for about 23,000 items (estimate from one 30-day ingest); leakage risk: the model may know what happened after an old item |

PLANNING also mentioned a short-window sentiment experiment. It was not run: two months (about 40 trading days)
cannot separate an effect from noise.

**MLflow and production loading**

| Option | Cost |
|---|---|
| **Local SQLite store for research; the batch refits on each run and never loads an artifact (recommended)** | no shared model registry |
| MLflow backend in a second Neon project, batch loads the registered model | another database, secrets and a version to keep in step; saves about 4 s of fitting |
| JSON result files only | no run history to compare |

## Decision (recommended, awaiting the user)

The bold options; production model **GARCH(1,1)** (`[selection] production`). `evaluate --check` fails when the
configured model is not the one the rule selects. A forecast stores `model_name` and `model_version`, and
`data_through`, so every number can be traced. scikit-learn was approved but is not needed and was not added.

## Result (test period 2023-10-23 to 2026-10-16, data SHA-256 c331b465e16e721d)

| Model | QLIKE | vs EWMA | p | MSE x1e8 | 95% VaR: instruments passing both | 99% breach rate |
|---|---|---|---|---|---|---|
| EWMA | -7.2532 | | | 247.4 | 34 of 36 | 1.20% |
| GARCH | -7.2886 | -0.0355 (30 of 36 better) | 0.007 | 245.3 | 32 of 36 | 1.28% |
| LightGBM | -7.2548 | -0.0017 (19 of 36 better) | 0.93 | 245.0 | 31 of 36 | 1.41% |

LightGBM ties EWMA, so the simpler model wins over it. GARCH's gain over EWMA is significant and it passes the gate.

## Consequences

- The model was selected on the same period it is reported on. With three candidates and one rule fixed beforehand
  the optimism is small but not zero; the live forecasts are the real test.
- LightGBM sees only price history. The same information in three numbers (GARCH) does better; a fair next step needs
  new information (intraday range, implied volatility, news), not more trees.
- LightGBM's VaR residuals come from a held-out year (252 days), so its 99% quantile rests on two or three points.
- Revisit when a year of classified news exists, when high / low prices are imported, or if `--check` fails after new
  data.
