# Volatility forecast: walk-forward results

Test period 2023-10-23 to 2026-10-16 (749 days), 36 instruments, horizon 1 day. Data SHA-256 `c331b465e16e721d`.

Lower is better for both. QLIKE values are negative by construction; compare differences.

## Pooled (mean over instruments)

| Model | Version | QLIKE | MSE x1e8 | Fallback forecasts |
|---|---|---|---|---|
| ewma | 1-lambda0.94 | -7.2532 | 247.370 | 0 |

## Per instrument

| Ticker | ewma QLIKE | ewma MSE x1e8 |
|---|---|---|
| AAPL | -7.241 | 92.7 |
| AGG | -10.550 | 0.0 |
| AMZN | -6.766 | 141.7 |
| BA | -6.625 | 157.0 |
| BAC | -7.278 | 52.8 |
| CAT | -6.736 | 99.2 |
| COST | -7.645 | 16.2 |
| CSCO | -7.117 | 123.9 |
| CVX | -7.455 | 27.8 |
| DIS | -7.050 | 108.1 |
| GLD | -7.774 | 28.9 |
| GOOGL | -6.774 | 92.0 |
| GS | -6.956 | 100.9 |
| HD | -7.432 | 14.5 |
| INTC | -5.300 | 2476.1 |
| IWM | -7.655 | 16.5 |
| JNJ | -7.874 | 12.8 |
| JPM | -7.416 | 43.8 |
| KO | -8.172 | 4.9 |
| LLY | -6.568 | 222.0 |
| META | -6.246 | 372.2 |
| MRK | -7.068 | 75.6 |
| MSFT | -7.228 | 103.8 |
| NVDA | -6.110 | 503.5 |
| ORCL | -5.692 | 1622.9 |
| PEP | -7.710 | 11.6 |
| PFE | -7.346 | 21.8 |
| PG | -7.945 | 6.3 |
| QQQ | -7.808 | 30.0 |
| SPY | -8.473 | 17.0 |
| TLT | -8.692 | 1.2 |
| TSLA | -5.651 | 1061.7 |
| UNH | -6.379 | 1157.4 |
| V | -7.684 | 24.6 |
| WMT | -7.224 | 48.1 |
| XOM | -7.476 | 16.1 |
