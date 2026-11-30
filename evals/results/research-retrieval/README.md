# RAG retrieval eval

Results of the `research-retrieval-eval` job ([ADR 0035](../../../docs/decisions/0035-retrieval-metrics-and-gate.md))
on the golden set `evals/rag_golden.json` ([ADR 0034](../../../docs/decisions/0034-rag-golden-set.md)).

- `latest.json` and `latest.md` are written by every run. `latest.md` is the PR comment and step summary.
- `baseline.json` is a committed `latest.json`. Copy it over only when a change is meant to raise the bar, or when the
  golden set changed (run with `accept-new-baseline`).

Cost 0. There is no LLM call, and in the `eval` profile no embedding model either: document vectors come from the
snapshot `data/embeddings/` and query vectors from the recordings `evals/replay/embeddings/`. Given one loaded
database, the run is deterministic. Two fresh loads can differ in two ways:
- they can build slightly different HNSW graphs, which showed once as ANN recall 0.996 on an unanswerable case
  ([ADR 0036](../../../docs/decisions/0036-hybrid-retrieval.md));
- keyword and hybrid ties break by chunk id, which is random per load, so those methods moved by up to 0.03
  ([ADR 0037](../../../docs/decisions/0037-deterministic-query-rewriting.md)).

The gated vector numbers did not move.
The files hold filing provenance and metrics only, no chunk text.

## How a run works

1. Every anchor (accession, item, verbatim span) is resolved to the chunks whose text contains the span. These
   chunks are of the configured chunker version and model. An anchor that matches no chunk fails the run.
2. Each question is embedded once (replayed). The top 10 chunks are then searched with every search method
   ([ADR 0036](../../../docs/decisions/0036-hybrid-retrieval.md)):
   - `VECTOR`: cosine similarity of the embeddings;
   - `KEYWORD`: Postgres full-text match of the question's words, ranked by `ts_rank_cd`;
   - `HYBRID`: 50 candidates from each side, fused by reciprocal rank (k = 60).

   Each method runs with query rewriting off and on
   ([ADR 0037](../../../docs/decisions/0037-deterministic-query-rewriting.md)).
   - Rewriting is deterministic, with "today" fixed to `briefwise.research.eval.as-of`.
   - It adds tickers from company names when there are none.
   - It adds a filing-date window from period phrases such as "Q3", "last quarter" or "in November".
   - If the narrowed query finds nothing, the original one runs.

   Each method and rewrite setting runs in two modes:
   - `UNFILTERED`: the question alone.
   - `FILTERED` (gated): the case's tickers as a filter, as the UI ticker filter supplies.
3. Methods with a vector side run with the HNSW index (`ANN`, what users get) and exactly (index scans off), to
   measure the index.
4. The configured method (`briefwise.research.search.mode`) with the configured rewrite setting
   (`briefwise.research.rewrite.enabled`) is gated. Its case results are in `results`, with `rewritten` showing
   what the rewrite added.
   - The other pairs appear in `comparison` (JSON, keys such as `VECTOR` and `VECTOR+REWRITE`).
   - They also appear in the "All search methods" table (Markdown).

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
`accept-new-baseline` makes it `BASELINE_ACCEPTED`. A different model, chunker, query provider or search method is
compared and named in the message. A changed rewrite setting is named the same way. A baseline without `method`
(written before slice 5) counts as `VECTOR`, and one without `rewrite` (before slice 6) counts as rewriting off.

## Search methods compared

Filtered, 38 answerable cases, nomic-embed-text v1.5, 2026-11-29
([ADR 0036](../../../docs/decisions/0036-hybrid-retrieval.md)):

| Method | recall@5 | hit@5 | MRR@10 | nDCG@10 |
|---|---|---|---|---|
| **Vector** (default, gated) | **0.579** | **0.605** | **0.395** | **0.438** |
| Keyword (Postgres full text) | 0.184 | 0.184 | 0.124 | 0.167 |
| Hybrid (RRF, k = 60) | 0.303 | 0.316 | 0.219 | 0.286 |

Full-text search has no IDF, so boilerplate that repeats common words ranks first. The golden questions are
paraphrases by design, so they rarely use the filing's exact words.

## Query rewriting

Filtered, 38 answerable cases, 2026-11-29, as-of 2026-11-29
([ADR 0037](../../../docs/decisions/0037-deterministic-query-rewriting.md)). Each cell is recall@5 / MRR@10:

| Method | Rewrite off | Rewrite on |
|---|---|---|
| **Vector** (gated with rewriting since 2026-11-29) | 0.579 / 0.395 | **0.632 / 0.472** |
| Keyword | 0.184 / 0.121 | 0.316 / 0.206 |
| Hybrid | 0.329 / 0.209 | 0.487 / 0.302 |

- **Gains.** The date window removes the same company's filings from other quarters.
  - Two misses become hits: "in November" and "Q3".
  - Three anchors move to rank 1.
- **Upper bound.** The phrase list was written with these questions in view, so the gain is an upper bound until
  held-out cases with other wordings are added.

## Run it locally

From `app/`, with the database loaded from the snapshots and the query recordings present. Load the database with
the `eval` profile too (job `filing-ingest`): it pins the corpus to the snapshot date
(`briefwise.research.ingest.as-of`), so the result does not depend on today's date.

```
SPRING_PROFILES_ACTIVE=local,job,eval java -jar target/briefwise-app-*.jar --briefwise.job=research-retrieval-eval
```

A new golden question first needs its query vector. Record it with `--briefwise.job=record-query-embeddings`, using
the `local` profile with Ollama running and without `eval`.
