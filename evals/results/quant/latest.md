# Volatility forecast: walk-forward results

Test period 2023-10-23 to 2026-10-16 (749 days), 36 instruments, horizon 1 day. Data SHA-256 `c331b465e16e721d`.

Lower is better for both. QLIKE values are negative by construction; compare differences.

## Pooled (mean over instruments)

| Model | Version | QLIKE | MSE x1e8 | Fallback forecasts |
|---|---|---|---|---|
| ewma | 1-lambda0.94 | -7.2532 | 247.370 | 0 |
| garch | 1-garch11-zero-mean-t | -7.2886 | 245.320 | 189 |
| lightgbm | 1-qlike-ratio-l15-r300 | -7.2548 | 245.032 | 0 |

## Against the EWMA baseline

Negative difference = better. p is the Diebold-Mariano test on daily mean QLIKE.

| Model | QLIKE difference | Instruments better | p | No worse than EWMA and VaR gate passed |
|---|---|---|---|---|
| garch | -0.0355 | 30 of 36 | 0.0068 | yes |
| lightgbm | -0.0017 | 19 of 36 | 0.93 | yes |

## VaR backtests

Instruments passing each test at p > 0.05, of 36. Gate: at least 80% pass both at 95%. A correct model still fails about one instrument in ten by chance.

| Model | Level | Breach rate (expected) | Kupiec | Christoffersen | Both | Gate |
|---|---|---|---|---|---|---|
| ewma | 95% | 4.93% (5%) | 36 | 34 | 34 | passed |
| ewma | 99% | 1.20% (1%) | 35 | 35 | 34 | reported only |
| garch | 95% | 4.97% (5%) | 34 | 34 | 32 | passed |
| garch | 99% | 1.28% (1%) | 31 | 35 | 30 | reported only |
| lightgbm | 95% | 5.47% (5%) | 36 | 31 | 31 | passed |
| lightgbm | 99% | 1.41% (1%) | 33 | 34 | 32 | reported only |

## Selection (ADR 0046)

Selected: **garch**. A more complex model must have a lower QLIKE than the simpler one with p < 0.05 and pass the VaR gate.

LightGBM, share of gain by feature: rv_ratio_66 16%, mkt_rv_ratio_5 15%, mkt_log_ewma 14%, mkt_rv_ratio_22 13%, mkt_ret_5 10%.

## Per instrument

| Ticker | ewma QLIKE | garch QLIKE | lightgbm QLIKE | ewma MSE x1e8 | garch MSE x1e8 | lightgbm MSE x1e8 |
|---|---|---|---|---|---|---|
| AAPL | -7.241 | -7.268 | -7.211 | 92.7 | 92.7 | 93.1 |
| AGG | -10.550 | -10.540 | -10.533 | 0.0 | 0.0 | 0.0 |
| AMZN | -6.766 | -6.789 | -6.725 | 141.7 | 140.8 | 140.9 |
| BA | -6.625 | -6.644 | -6.478 | 157.0 | 156.6 | 159.0 |
| BAC | -7.278 | -7.335 | -7.311 | 52.8 | 50.8 | 52.3 |
| CAT | -6.736 | -6.792 | -6.756 | 99.2 | 97.7 | 97.6 |
| COST | -7.645 | -7.688 | -7.663 | 16.2 | 16.0 | 16.0 |
| CSCO | -7.117 | -7.216 | -7.204 | 123.9 | 122.4 | 121.8 |
| CVX | -7.455 | -7.469 | -7.436 | 27.8 | 27.9 | 28.1 |
| DIS | -7.050 | -7.141 | -7.087 | 108.1 | 106.2 | 106.5 |
| GLD | -7.774 | -7.771 | -7.700 | 28.9 | 28.5 | 29.4 |
| GOOGL | -6.774 | -6.852 | -6.814 | 92.0 | 90.5 | 90.5 |
| GS | -6.956 | -6.997 | -6.982 | 100.9 | 98.7 | 99.1 |
| HD | -7.432 | -7.459 | -7.436 | 14.5 | 14.2 | 14.3 |
| INTC | -5.300 | -5.302 | -5.148 | 2476.1 | 2453.7 | 2466.0 |
| IWM | -7.655 | -7.677 | -7.636 | 16.5 | 16.3 | 16.6 |
| JNJ | -7.874 | -7.921 | -7.882 | 12.8 | 12.6 | 12.7 |
| JPM | -7.416 | -7.467 | -7.446 | 43.8 | 42.8 | 43.0 |
| KO | -8.172 | -8.186 | -8.145 | 4.9 | 4.8 | 4.9 |
| LLY | -6.568 | -6.602 | -6.550 | 222.0 | 220.0 | 219.0 |
| META | -6.246 | -6.419 | -6.271 | 372.2 | 365.8 | 365.6 |
| MRK | -7.068 | -7.148 | -7.087 | 75.6 | 74.2 | 74.2 |
| MSFT | -7.228 | -7.254 | -7.258 | 103.8 | 102.9 | 101.6 |
| NVDA | -6.110 | -6.101 | -6.080 | 503.5 | 500.3 | 501.7 |
| ORCL | -5.692 | -5.850 | -5.877 | 1622.9 | 1601.3 | 1591.7 |
| PEP | -7.710 | -7.746 | -7.721 | 11.6 | 11.5 | 11.6 |
| PFE | -7.346 | -7.347 | -7.312 | 21.8 | 21.7 | 21.9 |
| PG | -7.945 | -7.976 | -7.946 | 6.3 | 6.2 | 6.4 |
| QQQ | -7.808 | -7.832 | -7.781 | 30.0 | 29.8 | 30.0 |
| SPY | -8.473 | -8.515 | -8.447 | 17.0 | 16.8 | 17.1 |
| TLT | -8.692 | -8.689 | -8.685 | 1.2 | 1.2 | 1.2 |
| TSLA | -5.651 | -5.667 | -5.595 | 1061.7 | 1052.3 | 1061.2 |
| UNH | -6.379 | -6.218 | -6.466 | 1157.4 | 1166.1 | 1138.1 |
| V | -7.684 | -7.706 | -7.699 | 24.6 | 24.4 | 24.4 |
| WMT | -7.224 | -7.336 | -7.344 | 48.1 | 47.5 | 47.3 |
| XOM | -7.476 | -7.471 | -7.461 | 16.1 | 16.3 | 16.5 |
