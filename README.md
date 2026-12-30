# Briefwise

AI copilot for private banking Relationship Managers. Every morning it scans client portfolios, classifies
relevant news with an LLM, forecasts volatility and VaR with a backtested quant model, answers "why is X down?"
with cited evidence from SEC filings, and drafts a compliance-checked client commentary that the RM approves
before anything leaves the bank.

*Every number has a source, nothing reaches a client without human approval.*

Built with Java 25, Spring Boot 4, Spring AI 2.0, Kafka, PostgreSQL + pgvector and a Python quant pipeline,
with evaluation suites gating every merge, running for under 5 CHF a month.

> **Work in progress.** Synthetic data only. Not financial advice.

Design and decisions: [docs/DESIGN.md](docs/DESIGN.md), [docs/decisions/](docs/decisions/).

## RAG: vector vs keyword vs hybrid

"Why is X down?" is answered from SEC filings of the asked company: 110 filings (8-K, 10-Q, 10-K) of 9
companies, cut into 2,295 chunks and embedded with `nomic-embed-text` v1.5 in pgvector. Every choice below was
measured on a golden set of 45 questions (38 answerable with a verbatim anchor span, 7 unanswerable), written as
paraphrases so they rarely reuse the filing's words. Retrieval evals cost nothing: vectors and query embeddings are
committed snapshots.

**Retrieval** (filtered to the asked ticker, top 5 passages, 2026-11-29;
[ADR 0036](docs/decisions/0036-hybrid-retrieval.md), [ADR 0037](docs/decisions/0037-deterministic-query-rewriting.md)):

| Method | recall@5 | MRR@10 | recall@5 with query rewriting |
|---|---|---|---|
| **Vector** (cosine, HNSW) | **0.579** | **0.395** | **0.632** (used) |
| Keyword (Postgres full text) | 0.184 | 0.124 | 0.316 |
| Hybrid (reciprocal rank fusion, k = 60) | 0.303 | 0.219 | 0.487 |

- Keyword search loses: Postgres full text has no IDF, so boilerplate that repeats common words ranks first, and
  paraphrased questions rarely share the filing's words. Fusing it in pulls good vector hits down.
- Query rewriting is deterministic, with no LLM: company names become tickers, and "last quarter" or "in November"
  become a filing-date window. Its gain is an upper bound, because the phrase list was written with these questions
  in view.
- No reranker was built: a reranker only reorders what the search returns, and only 2 of the missed questions have
  their anchor in ranks 6 to 10, so it could recover little.

**Answers** (Claude Haiku 5.5 writes claims with a verbatim quote each; Claude Sonnet 5.5 judges whether the cited
passage supports every claim; Batch API, about 0.14 USD per run;
[ADR 0038](docs/decisions/0038-research-cited-answer.md), [ADR 0040](docs/decisions/0040-research-answer-eval.md)):

| Metric (2026-12-13, answer prompt v3) | Result | Floor |
|---|---|---|
| "I don't know" on unanswerable questions | 7/7 | >= 0.85 |
| Answered when the anchor passage was retrieved | 24/25 (0.96) | >= 0.80 |
| Claims judged SUPPORTED by their cited passage | 85/91 (0.934) | >= 0.90 |
| Claims judged UNSUPPORTED | 1/91 (0.011) | <= 0.05 |
| Compliance refusals | 0 | 0 |

- The judge was calibrated against 96 human labels first: agreement 0.95, Cohen's kappa 0.71. It disagreed only by
  being stricter than the human, never more lenient.
- Prompt v1 reached 0.875 SUPPORTED: its claims added filing types and dates the passage text does not state, widened
  scopes and turned table rows into causes. v2 fixed that but stopped answering when a question named a period in
  other words ("last spring"); v3 keeps both.
- Answered overall is 28/38: the remaining misses are retrieval misses (the anchor is not in the top 5).

Details: [retrieval results](evals/results/research-retrieval/README.md),
[answer results](evals/results/research-answer/latest.md).

## Volatility: EWMA vs GARCH vs LightGBM

Next-day volatility of 36 instruments, walk-forward over 749 trading days (2023-10 to 2026-10). Each forecast uses
only what was known the evening before; a test replaces the future with noise to prove it. Lower QLIKE is better.

| Model | QLIKE | Against EWMA | 95% VaR breached (target 5%) | Instruments passing both VaR tests |
|---|---|---|---|---|
| EWMA (fixed rule, the baseline) | -7.253 | | 4.9% | 34 of 36 |
| **GARCH(1,1)**, in production | -7.289 | better on 30 of 36, p = 0.007 | 5.0% | 32 of 36 |
| LightGBM (gradient boosting) | -7.255 | tie, p = 0.93 | 5.5% | 31 of 36 |

The machine learning model does not beat the fixed rule here: it sees the same price history and nothing else. The
classic three-parameter GARCH does, by a small but consistent margin. Full tables in
[evals/results/quant](evals/results/quant/latest.md), reasoning in
[ADR 0046](docs/decisions/0046-lightgbm-model-selection-and-mlflow.md).

On top of the forecasts, each portfolio gets a 95% VaR that counts that holdings do not all fall together (losses
passed it on 4.3 to 5.2% of 750 backtest days, against 0.3 to 3.1% for a simple sum), and three fixed alert rules
([ADR 0048](docs/decisions/0048-portfolio-var-and-alerts.md)). No LLM is involved.

## Local development

```sh
docker compose up -d                                              # Postgres + pgvector, Kafka, Ollama
docker compose exec ollama ollama pull nomic-embed-text:v1.5      # filing embeddings (ADR 0028), ~274 MB
docker compose exec ollama ollama pull llama3.1:8b                # optional: dev chat model, never for evals
cd app && ./mvnw verify                                           # needs Docker (Testcontainers), no model
```

Models are never pulled automatically. Filing vectors come from the committed snapshot in `data/embeddings/` by
default; `--briefwise.research.embedding.source=ollama` embeds live and rewrites the snapshot (ADR 0029).
