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

## Local development

```sh
docker compose up -d                                              # Postgres + pgvector, Kafka, Ollama
docker compose exec ollama ollama pull nomic-embed-text:v1.5      # filing embeddings (ADR 0028), ~274 MB
docker compose exec ollama ollama pull llama3.1:8b                # optional: dev chat model, never for evals
cd app && ./mvnw verify                                           # needs Docker (Testcontainers), no model
```

Models are never pulled automatically. Filing vectors come from the committed snapshot in `data/embeddings/` by
default; `--briefwise.research.embedding.source=ollama` embeds live and rewrites the snapshot (ADR 0029).
