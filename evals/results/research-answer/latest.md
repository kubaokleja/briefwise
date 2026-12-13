# Research answer eval

**PASSED**: compared with the baseline, max drop 5.0 pp

- "I don't know" accuracy 1.000 (7/7) meets >= 0.85
- answered rate (anchor retrieved) 0.960 (24/25) meets >= 0.80
- judge SUPPORTED 0.934 (85/91) meets >= 0.90
- judge UNSUPPORTED 0.011 (1/91) meets <= 0.05
- measured change: answer prompt v3 vs v1
- answered rate (anchor retrieved) 0.960 vs baseline 1.000 (-4.0 pp)
- judge SUPPORTED 0.934 vs baseline 0.875 (+5.9 pp)

Answers: claude-haiku-5-5 prompt v3, search VECTOR. Judge: claude-sonnet-5-5 prompt v1, calibrated, gated. Calibration (v1): 96 claims, agreement 0.95, kappa 0.71. Corpus 2026-11-29/chunks-1/512-64-100/nomic-embed-text:v1.5, 45 cases. Cost 0.1383388 USD (answers 0.01135855, judge 0.12698025).

| Metric | Value |
|---|---|
| "I don't know" accuracy (unanswerable) | 1.000 (7/7) |
| Answered, anchor retrieved | 0.960 (24/25) |
| Answered, all answerable | 0.737 (28/38) |
| Judge SUPPORTED | 0.934 (85/91) |
| Judge PARTIAL | 0.055 (5/91) |
| Judge UNSUPPORTED | 0.011 (1/91) |
| No judge verdict | 0.000 (0/91) |
| Compliance refusals | 0 |
| Fallbacks (unusable answer) | 0 |
| Claims kept by the validator | 0.938 (91/97) |
| Drop reasons | QUOTE_NOT_FOUND 2, UNGROUNDED_NUMBER 4 |
| Anchor cited (answered) | 0.821 (23/28) |

## Cases to look at

Wrong status for the case kind, or a kept claim not judged SUPPORTED.

| Case | Kind | Status | Anchor retrieved | Verdicts |
|---|---|---|---|---|
| amzn-01 | ANSWERABLE | NO_ANSWER | no |  |
| amzn-03 | ANSWERABLE | ANSWERED | no | PARTIAL |
| msft-01 | ANSWERABLE | ANSWERED | yes | SUPPORTED, SUPPORTED, SUPPORTED, PARTIAL, SUPPORTED, SUPPORTED |
| msft-03 | ANSWERABLE | ANSWERED | yes | SUPPORTED, SUPPORTED, PARTIAL |
| jpm-03 | ANSWERABLE | NO_ANSWER | no |  |
| jnj-01 | ANSWERABLE | ANSWERED | yes | SUPPORTED, SUPPORTED, SUPPORTED, SUPPORTED, PARTIAL |
| ko-03 | ANSWERABLE | NO_ANSWER | no |  |
| pg-02 | ANSWERABLE | NO_ANSWER | no |  |
| xom-02 | ANSWERABLE | NO_ANSWER | no |  |
| xom-03 | ANSWERABLE | NO_ANSWER | yes |  |
| multi-01 | MULTI_TICKER | NO_ANSWER | no |  |
| multi-02 | MULTI_TICKER | NO_ANSWER | no |  |
| multi-03 | MULTI_TICKER | ANSWERED | yes | SUPPORTED, SUPPORTED, SUPPORTED, UNSUPPORTED, SUPPORTED |
| multi-04 | MULTI_TICKER | ANSWERED | yes | SUPPORTED, PARTIAL |
| multi-05 | MULTI_TICKER | NO_ANSWER | no |  |
| multi-06 | MULTI_TICKER | NO_ANSWER | no |  |
