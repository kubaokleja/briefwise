# AI notes

One page per use of AI in Briefwise: what it is, why it was chosen, what was measured and where it fails. Facts come
from the code, the ADRs and the eval results; our own ideas are marked "(suggestion)".

Suggested reading order (suggestion): each note builds on the ones before it.

| # | Note | About | Why here |
|---|---|---|---|
| | **One LLM call, from start to finish** | | |
| 1 | [news-classification](news-classification.md) | Structured output, few-shot, effort | The simplest call, and the pattern the later ones follow |
| 2 | [classification-eval](classification-eval.md) | Golden set and regression gate | How we know that call is good enough |
| 3 | [caching-budgets-batch](caching-budgets-batch.md) | Prompt caching, daily budgets, Batch API | What the call and its eval cost |
| 4 | [replay-provider](replay-provider.md) | Recorded answers for CI and demo | How it is tested without paying |
| 5 | [injection-screening](injection-screening.md) | Delimited data blocks and pattern screening | What protects it from hostile text |
| | **Cited answers (RAG)** | | |
| 6 | [chunking-embeddings](chunking-embeddings.md) | Chunking, embedding model, pgvector | Prepares the filings for search |
| 7 | [retrieval](retrieval.md) | Vector vs keyword vs hybrid, query rewriting | Finds the passages |
| 8 | [cited-answers](cited-answers.md) | Claim validation and "I don't know" | Turns passages into a checked answer |
| 9 | [llm-judge](llm-judge.md) | LLM-as-judge and its calibration | Checks what code cannot |
| | **Quant (not an LLM)** | | |
| 10 | [volatility-forecasting](volatility-forecasting.md) | GARCH, VaR and the walk-forward backtest | Independent; can be read at any time |

## Template

```markdown
# <Technique>: <where it is used>

**Problem:** what would go wrong without it
**What we use:** technique, model, settings; link to the class and the ADR
**Why this one:** the deciding reason, with the measured number
**Alternatives:** 2 or 3, and when each would be the better choice
**Result:** metric, cost, latency; say "not measured" when it was not
**Known weakness:** how it fails today, with a real example
**In production:** what a bank would need to change
**Interview questions:** 3 questions with short answers
```
