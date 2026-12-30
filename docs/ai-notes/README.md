# AI notes

One page per use of AI in Briefwise: what it is, why it was chosen, what was measured and where it fails. Facts come
from the code, the ADRs and the eval results; our own ideas are marked "(suggestion)".

| Note | About |
|---|---|
| [news-classification](news-classification.md) | Structured output, few-shot, effort |
| [caching-budgets-batch](caching-budgets-batch.md) | Prompt caching, daily budgets, Batch API |
| [replay-provider](replay-provider.md) | Recorded answers for CI and demo |
| [injection-screening](injection-screening.md) | Delimited data blocks and pattern screening |
| [classification-eval](classification-eval.md) | Golden set and regression gate |
| [chunking-embeddings](chunking-embeddings.md) | Chunking, embedding model, pgvector |
| [retrieval](retrieval.md) | Vector vs keyword vs hybrid, query rewriting |
| [cited-answers](cited-answers.md) | Claim validation and "I don't know" |
| [llm-judge](llm-judge.md) | LLM-as-judge and its calibration |
| [volatility-forecasting](volatility-forecasting.md) | GARCH, VaR and the walk-forward backtest (not an LLM) |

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
