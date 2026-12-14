# 0041. Embedding model comparison: keep nomic-embed-text v1.5

- Status: Accepted
- Date: 2026-12-14

## Context

[ADR 0028](0028-embedding-model.md) chose `nomic-embed-text` v1.5 and planned a comparison with two newer local
models, `embeddinggemma-2` and `qwen3-embedding:0.6b`, with the rule "if one wins clearly, a new ADR switches the
model". The comparison ran on this laptop (CPU Ollama) between 2026-11-29 and 2026-12-14.

Method: each model embedded the pinned corpus (110 filings of 9 companies, 2,295 chunks, chunker
`chunks-1/512-64-100`) into a throwaway database with the prefixes from its model card (`embeddinggemma-2`:
`title: none | text: ` / `task: search result | query: `; qwen3: no document prefix, query instruction
`Instruct: Given a web search query, retrieve relevant passages that answer the query\nQuery:`). Then
`research-retrieval-eval` ran on the same golden set (45 cases, 38 answerable, golden SHA-256 `88370b47…`) with live
query embeddings, plain vector search, no query rewriting, so it compares with nomic's `VECTOR` row in
`evals/results/research-retrieval/baseline.json`.

## Options

| Model | filtered recall@5 | hit@5 | MRR@10 | nDCG@10 | Ingest on this laptop |
|---|---|---|---|---|---|
| 1. `nomic-embed-text` v1.5 (current) | 0.579 | 0.605 | 0.395 | 0.438 | 74 min |
| 2. `embeddinggemma-2` | 0.618 | 0.658 | 0.423 | 0.473 | 157 min |
| 3. `qwen3-embedding:0.6b` | 0.592 | 0.632 | 0.420 | 0.474 | several hours (about 5 min per filing; run interrupted twice for low memory) |

ANN recall@5 was 1.000 for both new models. With query rewriting ([ADR 0037](0037-deterministic-query-rewriting.md)),
nomic reaches recall@5 0.632 and MRR@10 0.472, better than either new model without it.

1. **Keep nomic.** No migration work; fastest ingest; smallest memory footprint.
2. **Switch to `embeddinggemma-2`.** +0.039 recall@5, about 1.5 found anchors out of 38: within the noise of this
   golden set. Costs a full re-embed (twice as slow), new vector snapshot and query recordings, a new retrieval
   baseline and a re-run of the paid answer eval.
3. **Switch to `qwen3-embedding:0.6b`.** +0.013 recall@5 (about 0.5 anchors), the same migration cost, and the
   slowest ingest by far.

## Decision

Keep `nomic-embed-text` v1.5 (option 1). Neither alternative wins clearly by ADR 0028's rule; the gains are smaller
than what query rewriting already adds, and a switch has a real migration cost. ADR 0028 stays in force. The
comparison databases `briefwise_cmp_gemma` and `briefwise_cmp_qwen` were dropped; the raw results stay outside the
repository.

## Consequences

- No change to configuration, snapshots, recordings or baselines.
- The `request-dimensions` property added for the comparison (Matryoshka cut, ADR 0028) stays; it is harmless with
  nomic (`false`).
- Revisit if the golden set grows enough to separate the models (a gap of a few cases is noise at 38 answerable
  cases), if the corpus moves beyond SEC filings, or with the hosted / finance models listed in ADR 0028 option 4.
