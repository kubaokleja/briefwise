# RAG retrieval eval

Results of the `research-retrieval-eval` job ([ADR 0035](../../../docs/decisions/0035-retrieval-metrics-and-gate.md))
on the golden set `evals/rag_golden.json` ([ADR 0034](../../../docs/decisions/0034-rag-golden-set.md)).

- `latest.json` and `latest.md` are written by every run. `latest.md` is the PR comment and step summary.
- `baseline.json` is a committed `latest.json`. Copy it over only when a change is meant to raise the bar, or when the
  golden set changed (run with `accept-new-baseline`).

Cost 0. There is no LLM call, and in the `eval` profile no embedding model either: document vectors come from the
snapshot `data/embeddings/` and query vectors from the recordings `evals/replay/embeddings/`. The run is deterministic.
The files hold filing provenance and metrics only, no chunk text.

## How a run works

1. Every anchor (accession, item, verbatim span) is resolved to the chunks whose text contains the span. These
   chunks are of the configured chunker version and model. An anchor that matches no chunk fails the run.
2. Each question is embedded once (replayed). The top 10 chunks are then searched in two modes:
   - `UNFILTERED`: the question alone.
   - `FILTERED` (gated): the case's tickers as a filter, as the UI ticker filter or query rewriting supply.
3. Both modes run with the HNSW index (`ANN`, what users get) and exactly (index scans off), to measure the index.

## Metrics

All metrics except ANN recall are averaged over the answerable and multi-ticker cases. Every case weighs the same
(macro average).

The anchors of one company are alternatives and form one *group*. A group is *found* when any chunk of any of its
anchors is within the cut-off.

| Metric | Per case | Why |
|---|---|---|
| recall@5 (gated) | share of the case's companies (groups) found in the top 5 | the answer step sees about 5 passages |
| hit@5 | 1 if any group is in the top 5 (equals recall@5 for one company) | at least something to answer from |
| MRR@10 | 1 / rank of the first relevant chunk in the top 10, else 0 | the best passage should come first |
| nDCG@10 | each group earns 1/log2(rank+1) at its first chunk; divided by the ideal | rank-aware, several companies |
| ANN recall@5 | share of the exact top 5 that the index also returned (all cases) | HNSW quality; below about 0.95, revisit ADR 0030 |

The top-1 similarity of unanswerable cases is listed next to that of answerable cases. If the two do not overlap, a
similarity threshold could say "I don't know" before the model is called (slice 7 decision).

## Gate

`PASSED` if filtered recall@5 is at least the baseline's value (tolerance 1e-9). `REGRESSED` otherwise. A run
against another golden set (other case count or SHA-256) is `NOT_COMPARABLE`, which fails the run, unless
`accept-new-baseline` makes it `BASELINE_ACCEPTED`. A different model, chunker or query provider is compared and
named in the message.

## Run it locally

From `app/`, with the database loaded from the snapshots and the query recordings present. Load the database with
the `eval` profile too (job `filing-ingest`): it pins the corpus to the snapshot date
(`briefwise.research.ingest.as-of`), so the result does not depend on today's date.

```
SPRING_PROFILES_ACTIVE=local,job,eval java -jar target/briefwise-app-*.jar --briefwise.job=research-retrieval-eval
```

A new golden question first needs its query vector. Record it with `--briefwise.job=record-query-embeddings`, using
the `local` profile with Ollama running and without `eval`.
