# 0031. No B-tree index on research_chunks.embedding_model

- Status: Accepted
- Date: 2026-11-15

## Context

[ADR 0030](0030-vector-storage.md) planned B-tree indexes on `(ticker, filed_at)` and on `embedding_model` next to
the HNSW index, because every search filters on `embedding_model` and the snapshot export reads one model.

`embedding_model` holds a single value per database: vectors of two models are never mixed, and a model switch
re-embeds everything. A comparison model (slice 4) goes into a throwaway database. An index on that column therefore
filters nothing.

`ChunkRepositoryAdapterIT` (2026-11-15, pgvector 0.8.7) showed the cost. For `WHERE embedding_model = ? ORDER BY
embedding <=> ? LIMIT 5`, the planner chose `Index Scan using research_chunks_model_idx`, then sorted every matching
row by distance, instead of the HNSW index. On a small table the B-tree looked cheaper, so the index never served the
query it was meant for. With real statistics the planner might choose differently, but the B-tree can only compete
with HNSW, never help it.

## Options

1. **Keep the index (ADR 0030).** The export query and the model filter could use it in theory. In practice it is a
   competing access path with no selectivity, and it adds write cost on every insert.
2. **Drop it.** The model filter is applied while HNSW is scanned (iterative scan keeps top-k filled). The export
   reads the whole table, where a sequential scan is the right plan anyway.
3. **Composite or partial index** (for example `(embedding_model, ticker)`). This only adds value once a database
   holds several models, which ADR 0030 rules out.

## Decision

Option 2. V19 creates `research_chunks_filing_idx (filing_id)` (replace and count per filing),
`research_chunks_ticker_idx (ticker, filed_at)` and the HNSW index, but no index on `embedding_model`. The rest of
ADR 0030 stands, including the rule that every search filters on `embedding_model`.

Since V19 had not been applied to any shared database yet (local and Testcontainers only), it was changed in place.

## Consequences

- Unfiltered searches (all tickers) go through HNSW. `ChunkRepositoryAdapterIT` checks this with `EXPLAIN` (sequential
  scan disabled, because the test table is tiny).
- With a ticker filter the planner may still prefer `(ticker, filed_at)` and an exact sort. That is correct (100 %
  recall) and cheap for one ticker's ~250 chunks. The slice 4 eval shows which plan runs on the real corpus.
- Revisit if a database ever holds vectors of more than one model.
