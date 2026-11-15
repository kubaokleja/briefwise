# 0030. Vector storage: own pgvector table, vector(768), HNSW with iterative scan, cosine

- Status: Accepted; the `embedding_model` B-tree index superseded by [0031](0031-no-btree-index-on-embedding-model.md), the Neon `REINDEX` rule by [0033](0033-neon-pgvector-086-no-routine-reindex.md)
- Date: 2026-11-15

## Context

About 2,300 filing chunks of up to 512 tokens ([ADR 0027](0027-filing-chunking.md)) get 768-dimension vectors from
`nomic-embed-text` ([ADR 0028](0028-embedding-model.md)), which also arrive from a committed snapshot
([ADR 0029](0029-embeddings-without-ollama.md)). DESIGN keeps one database: Postgres + pgvector, with no separate
vector database ([DESIGN 6](../DESIGN.md#6-architecture)). Flyway is the only schema source.

Facts checked 2026-11-15:

- Versions: pgvector 0.8.7 locally (`pgvector/pgvector:0.8.7-pg16`, also in Testcontainers). Neon offers 0.8.0 for
  our Postgres 16 project (0.8.6 only on PG18).
- 0.8.3 / 0.8.4 fixed possible HNSW index corruption and "graph not repaired" errors during vacuum, so Neon PG16 has
  neither fix.
- Iterative index scans exist since 0.8.0.
- Limits: HNSW indexes `vector` up to 2,000 dimensions and `halfvec` up to 4,000. Storage is 4 × dims + 8 bytes for
  `vector` and 2 × dims + 8 for `halfvec`.
- HNSW defaults: `m` 16, `ef_construction` 64, query `hnsw.ef_search` 40.
- Filtering: "With approximate indexes, filtering is applied after the index is scanned". With a filter matching 10 %
  of rows and `ef_search` 40, about 4 rows come back. One ticker is about 11 % of our chunks.
- Spring AI 2.0.2 `PgVectorStore`: fixed table `id, content, metadata json, embedding`; filters as JSON path over
  `metadata`; embeds documents itself through an `EmbeddingModel` on `add()`; no `halfvec`; no HNSW parameters
  (`m`, `ef_construction`, `ef_search`); HNSW or IVFFlat, cosine by default.

## Options

**Store**
1. **Own table + JDBC.** Flyway owns it: real filter columns, a foreign key to sections, `chunker_version` and
   `embedding_model`. Our `EmbeddingPort` embeds, applying the prefixes, header, `truncate: false` and metrics. It
   needs more code: insert, search and snapshot load.
2. **`PgVectorStore`** (`initialize-schema: false`, table created by Flyway in its shape). Less code, but metadata
   in JSON, no foreign keys, and its own embedding path that bypasses ADR 0027 / 0028.

**Type**
1. **`vector(768)`**: float32, 3,080 bytes per row, about 7 MB for the corpus plus the index. Same format as the
   snapshot.
2. **`halfvec(768)`**: half the space, with a small precision loss. It pays off only for a far larger corpus.

**Query execution**
1. **HNSW with iterative scan.** `m` 16, `ef_construction` 64; per query `ef_search` 100 and
   `iterative_scan = strict_order`, so filtered queries still fill top-k.
2. **Exact search, no index.** Milliseconds at 2,300 rows with 100 % recall, but no HNSW, and it grows linearly
   with the corpus.
3. **HNSW with defaults.** Filtered queries can silently return fewer than k rows.

**Distance**
1. **Cosine** (`<=>`, `vector_cosine_ops`). Correct whether or not vectors are normalised.
2. **Inner product** (`<#>`). Slightly faster, but correct only for unit vectors, and Ollama does not state that
   its vectors are normalised.

**JDBC binding**
1. **Text with a `?::vector` cast** (`'[0.12,...]'`). No dependency; about 8 KB of text per row.
2. **`com.pgvector:pgvector`** (`PGvector`). Typed and binary, but a new dependency.

## Decision

- **Store:** own table `research_chunks` (Flyway V19) with a JDBC adapter (`JdbcClient`) in
  `research/infrastructure/persistence`. Spring AI `PgVectorStore` is not used, and the vector-store starter is not
  added.
- **Columns:**
  - `id` UUID; `section_id` FK -> `research_filing_sections` `ON DELETE CASCADE`; `filing_id`;
  - `ordinal`, `UNIQUE (section_id, ordinal)`; `text`, `token_count`, `chunker_version`;
  - `ticker`, `form`, `filed_at`, copied from the filing so filters need no join;
  - `embedding vector(768) NOT NULL`, `embedding_model`, `created_at`, `updated_at`.
  - B-tree indexes on `(ticker, filed_at)` and `embedding_model`.
- **Type:** `vector(768)`. Another dimension needs a migration. In the slice 4 comparison `qwen3-embedding` is
  asked for 768 dimensions (Matryoshka, Ollama `dimensions`), so all three models fit the same schema.
- **Index:** `USING hnsw (embedding vector_cosine_ops) WITH (m = 16, ef_construction = 64)`.
- **Query:** inside the search transaction, `SET LOCAL hnsw.ef_search = 100` and
  `SET LOCAL hnsw.iterative_scan = strict_order`, then `ORDER BY embedding <=> ?::vector LIMIT k` with filters on
  `embedding_model` (always the configured model), `ticker`, `form` and `filed_at`. Similarity is reported as
  `1 - distance`.
- **Measurement:** in slice 4 the eval also reports ANN recall, meaning HNSW top-k against exact top-k (index
  disabled with `SET LOCAL enable_indexscan = off`). The repository IT checks with `EXPLAIN` that the HNSW index is
  used.
- **Binding:** text with a `?::vector` cast (option 1), formatted and parsed in the adapter. No new dependency.
- **Neon:** after loading or replacing the snapshot, run `REINDEX INDEX` on the HNSW index. This works around the
  missing 0.8.3 / 0.8.4 vacuum fixes, since deletes happen only on `REPLACED` filings. `maintenance_work_mem` stays at
  the Neon default: the graph is small.

## Consequences

- The schema is fully Flyway-owned and checked by `FlywayBaselineIT`. Filters are plain SQL columns, and chunks
  disappear with their section on re-ingest.
- About 7 MB of vectors plus an HNSW index of similar size, together with the text: a few tens of MB in Neon,
  far below 0.5 GB.
- Search code is ours: SQL, `SET LOCAL` and text formatting, which Spring AI would otherwise hide. It is the place to
  learn HNSW behaviour.
- `strict_order` keeps exact distance order. If iterative scans get slow with narrow filters, the next step is
  `hnsw.max_scan_tuples` (default 20,000).
- Neon lags local by seven patch versions (0.8.0 vs 0.8.7). Revisit if Neon offers a newer pgvector for PG16, or if
  the project moves to PG18.
- Revisit the type (`halfvec`) or the index parameters if the corpus grows by an order of magnitude, or if the
  slice 4 ANN recall is below about 0.95.
