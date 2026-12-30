# Volatility forecast: walk-forward results

Test period 2023-10-23 to 2026-10-16 (749 days), 36 instruments, horizon 1 day. Data SHA-256 `c331b465e16e721d`.

Lower is better for both. QLIKE values are negative by construction; compare differences.

## Pooled (mean over instruments)

| Model | Version | QLIKE | MSE x1e8 | Fallback forecasts |
|---|---|---|---|---|
| ewma | 1-lambda0.94 | -7.2532 | 247.370 | 0 |
| garch | 1-garch11-zero-mean-t | -7.2886 | 245.320 | 189 |

## Against the EWMA baseline

Negative difference = better. p is the Diebold-Mariano test on daily mean QLIKE.

| Model | QLIKE difference | Instruments better | p | No worse than EWMA and VaR gate passed |
|---|---|---|---|---|
| garch | -0.0355 | 30 of 36 | 0.0068 | yes |

## VaR backtests

Instruments passing each test at p > 0.05, of 36. Gate: at least 80% pass both at 95%. A correct model still fails about one instrument in ten by chance.

| Model | Level | Breach rate (expected) | Kupiec | Christoffersen | Both | Gate |
|---|---|---|---|---|---|---|
| ewma | 95% | 4.93% (5%) | 36 | 34 | 34 | passed |
| ewma | 99% | 1.20% (1%) | 35 | 35 | 34 | reported only |
| garch | 95% | 4.97% (5%) | 34 | 34 | 32 | passed |
| garch | 99% | 1.28% (1%) | 31 | 35 | 30 | reported only |

## Per instrument

| Ticker | ewma QLIKE | garch QLIKE | ewma MSE x1e8 | garch MSE x1e8 |
|---|---|---|---|---|
| AAPL | -7.241 | -7.268 | 92.7 | 92.7 |
| AGG | -10.550 | -10.540 | 0.0 | 0.0 |
| AMZN | -6.766 | -6.789 | 141.7 | 140.8 |
| BA | -6.625 | -6.644 | 157.0 | 156.6 |
| BAC | -7.278 | -7.335 | 52.8 | 50.8 |
| CAT | -6.736 | -6.792 | 99.2 | 97.7 |
| COST | -7.645 | -7.688 | 16.2 | 16.0 |
| CSCO | -7.117 | -7.216 | 123.9 | 122.4 |
| CVX | -7.455 | -7.469 | 27.8 | 27.9 |
| DIS | -7.050 | -7.141 | 108.1 | 106.2 |
| GLD | -7.774 | -7.771 | 28.9 | 28.5 |
| GOOGL | -6.774 | -6.852 | 92.0 | 90.5 |
| GS | -6.956 | -6.997 | 100.9 | 98.7 |
| HD | -7.432 | -7.459 | 14.5 | 14.2 |
| INTC | -5.300 | -5.302 | 2476.1 | 2453.7 |
| IWM | -7.655 | -7.677 | 16.5 | 16.3 |
| JNJ | -7.874 | -7.921 | 12.8 | 12.6 |
| JPM | -7.416 | -7.467 | 43.8 | 42.8 |
| KO | -8.172 | -8.186 | 4.9 | 4.8 |
| LLY | -6.568 | -6.602 | 222.0 | 220.0 |
| META | -6.246 | -6.419 | 372.2 | 365.8 |
| MRK | -7.068 | -7.148 | 75.6 | 74.2 |
| MSFT | -7.228 | -7.254 | 103.8 | 102.9 |
| NVDA | -6.110 | -6.101 | 503.5 | 500.3 |
| ORCL | -5.692 | -5.850 | 1622.9 | 1601.3 |
| PEP | -7.710 | -7.746 | 11.6 | 11.5 |
| PFE | -7.346 | -7.347 | 21.8 | 21.7 |
| PG | -7.945 | -7.976 | 6.3 | 6.2 |
| QQQ | -7.808 | -7.832 | 30.0 | 29.8 |
| SPY | -8.473 | -8.515 | 17.0 | 16.8 |
| TLT | -8.692 | -8.689 | 1.2 | 1.2 |
| TSLA | -5.651 | -5.667 | 1061.7 | 1052.3 |
| UNH | -6.379 | -6.218 | 1157.4 | 1166.1 |
| V | -7.684 | -7.706 | 24.6 | 24.4 |
| WMT | -7.224 | -7.336 | 48.1 | 47.5 |
| XOM | -7.476 | -7.471 | 16.1 | 16.3 |
