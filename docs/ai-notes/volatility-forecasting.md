# Volatility forecasting: next-day risk per instrument

**Problem:** an RM needs to know which positions are likely to swing hard tomorrow. A flat historical average reacts
too slowly: volatility comes in clusters.

**What we use:** GARCH(1,1) per instrument (zero mean, Student-t errors, `arch` for estimation), refitted on every
run, plus filtered historical simulation for the 95% / 99% VaR: past returns divided by their forecast volatility
give the shape of the tail, tomorrow's forecast gives its size. Code: `quant/src/briefwise_quant/`
(`forecasting.py`, `models/garch.py`, `var.py`). Settings: `model_config.toml`.
[ADR 0044](../decisions/0044-forecast-horizon-target-and-walk-forward.md),
[0045](../decisions/0045-garch-specification-var-method-and-backtest-gate.md),
[0046](../decisions/0046-lightgbm-model-selection-and-mlflow.md) (accepted; the sentiment feature is still open).

**What the RM sees:** the forecast per position (heatmap), the forecast next to realised volatility (chart), and
fixed-rule alerts, each with model version and data date ([ADR 0048](../decisions/0048-portfolio-var-and-alerts.md)).

**Why this one:** it was the only candidate that beat the EWMA baseline by more than chance: QLIKE -7.289 against
-7.253, better on 30 of 36 instruments, Diebold-Mariano p = 0.007.

**Alternatives:**
- EWMA: one fixed parameter, nothing to estimate. Better if the VaR tests matter more than forecast accuracy (34 of
  36 instruments pass both, GARCH 32) or for an instrument with a short history.
- LightGBM: decision trees on lagged volatility and market features. Would be the better choice with new
  information to feed it (intraday range, implied volatility, a year of news); on prices alone it tied EWMA (p = 0.93).
- GJR-GARCH: lets falls raise volatility more than rises. Plausible for shares; implemented as a switch, not measured.

**Result:** walk-forward over 749 days, 36 instruments. 95% VaR breached on 4.97% of days (target 5%), 99% VaR on
1.28% (target 1%). One production forecast run for 36 instruments took about 4 s on a laptop; the three-model
evaluation about 4 minutes. Cost 0 USD (no LLM).

**Known weakness:**
- It only reads prices. An earnings release or a ruling tomorrow is invisible to it.
- At 99% it is weaker than the baseline (30 of 36 instruments pass both tests, EWMA 34): extreme losses happen
  more often than the number says.
- It is worse than EWMA on AGG, GLD, NVDA, TLT, UNH and XOM. ORCL breached its 95% VaR on 7.1% of days.
- The optimiser failed in some refits (ORCL, INTC, BA, AGG; 189 forecasts), which then used EWMA and are flagged.
- The model was picked on the same period that is reported.

**In production:** licensed market data with intraday prices; monitoring of breaches on live forecasts with an alert
when they drift from 5%; independent model validation and a model inventory entry before an RM relies on it; VaR
horizons required by the bank's risk policy (often 10 days), which this does not cover. (suggestion)

**Interview questions:**
1. *How do you know your backtest does not leak the future?* A test replaces all returns after a date with noise and
   requires every earlier forecast to be unchanged. Deliberately leaky inputs show that it fails when it should. The
   first version of the check missed a model peeking at the outcome itself, because forecasts are dated by the day
   they are for; the deliberate-leak test exposed that.
2. *Why QLIKE and not mean squared error?* The true variance is never observed, only a noisy squared return. Both
   still rank models correctly, but MSE is dominated by a few wild days, and QLIKE punishes under-forecasting risk
   harder, which is the costlier mistake.
3. *Why did machine learning not win?* Daily volatility is mostly explained by how volatile the last days were,
   which GARCH captures with three parameters. LightGBM had the same information and more ways to fit noise.
