# Research answer eval

**NO_BASELINE**: no baseline yet; commit latest.json as baseline.json to start the drop check

- "I don't know" accuracy 1.000 (7/7) meets >= 0.85
- answered rate (anchor retrieved) 1.000 (25/25) meets >= 0.80
- judge SUPPORTED 0.875 (84/96) misses >= 0.90 (not gated: judge not calibrated)
- judge UNSUPPORTED 0.000 (0/96) meets <= 0.05

Answers: claude-haiku-5-5 prompt v1, search VECTOR. Judge: claude-sonnet-5-5 prompt v1, not calibrated, reported only. Corpus 2026-11-29/chunks-1/512-64-100/nomic-embed-text:v1.5, 45 cases. Cost 0.14695919 USD (answers 0.01200819, judge 0.134951).

| Metric | Value |
|---|---|
| "I don't know" accuracy (unanswerable) | 1.000 (7/7) |
| Answered, anchor retrieved | 1.000 (25/25) |
| Answered, all answerable | 0.763 (29/38) |
| Judge SUPPORTED | 0.875 (84/96) |
| Judge PARTIAL | 0.125 (12/96) |
| Judge UNSUPPORTED | 0.000 (0/96) |
| No judge verdict | 0.000 (0/96) |
| Compliance refusals | 0 |
| Fallbacks (unusable answer) | 0 |
| Claims kept by the validator | 0.950 (96/101) |
| Drop reasons | QUOTE_NOT_FOUND 1, UNGROUNDED_NUMBER 4 |
| Anchor cited (answered) | 0.828 (24/29) |

## Cases to look at

Wrong status for the case kind, or a kept claim not judged SUPPORTED.

| Case | Kind | Status | Anchor retrieved | Verdicts |
|---|---|---|---|---|
| amzn-01 | ANSWERABLE | NO_ANSWER | no |  |
| amzn-03 | ANSWERABLE | NO_ANSWER | no |  |
| msft-02 | ANSWERABLE | ANSWERED | yes | SUPPORTED, SUPPORTED, SUPPORTED, PARTIAL |
| msft-04 | ANSWERABLE | ANSWERED | yes | SUPPORTED, SUPPORTED, SUPPORTED, SUPPORTED, SUPPORTED, PARTIAL |
| jpm-03 | ANSWERABLE | NO_ANSWER | no |  |
| jpm-04 | ANSWERABLE | ANSWERED | yes | SUPPORTED, SUPPORTED, SUPPORTED, PARTIAL |
| jnj-01 | ANSWERABLE | ANSWERED | yes | SUPPORTED, SUPPORTED, SUPPORTED, PARTIAL, SUPPORTED |
| jnj-03 | ANSWERABLE | ANSWERED | yes | PARTIAL, SUPPORTED, PARTIAL, SUPPORTED |
| ko-02 | ANSWERABLE | ANSWERED | yes | PARTIAL, PARTIAL, SUPPORTED, SUPPORTED, SUPPORTED |
| ko-03 | ANSWERABLE | NO_ANSWER | no |  |
| pg-02 | ANSWERABLE | NO_ANSWER | no |  |
| xom-02 | ANSWERABLE | NO_ANSWER | no |  |
| xom-03 | ANSWERABLE | ANSWERED | yes | SUPPORTED, PARTIAL, SUPPORTED |
| multi-01 | MULTI_TICKER | NO_ANSWER | no |  |
| multi-02 | MULTI_TICKER | NO_ANSWER | no |  |
| multi-03 | MULTI_TICKER | ANSWERED | yes | SUPPORTED, PARTIAL, PARTIAL, SUPPORTED |
| multi-05 | MULTI_TICKER | NO_ANSWER | no |  |
| multi-06 | MULTI_TICKER | ANSWERED | no | PARTIAL |
