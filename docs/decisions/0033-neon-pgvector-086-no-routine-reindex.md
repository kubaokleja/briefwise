# 0033. Neon runs pgvector 0.8.6: no routine REINDEX after a snapshot load

- Status: Accepted
- Date: 2026-11-15

## Context

[ADR 0030](0030-vector-storage.md) assumed that our Neon project (Postgres 16) offers pgvector 0.8.0, which has
neither the 0.8.3 nor the 0.8.4 fix for possible HNSW index corruption and "graph not repaired" errors during
vacuum. As a workaround it required `REINDEX INDEX research_chunks_embedding_idx` after every load or replacement of
the vector snapshot.

During the first Neon load (2026-11-15) the project reported `pg_extension.extversion = 0.8.6`. Locally and in
Testcontainers we run 0.8.7. Neon's extension page had listed 0.8.0 for PG16; the installed version is what counts.
With 0.8.6 both fixes are present, so the workaround is no longer needed.

The first load did run the `REINDEX` (2,295 rows, 9 MB index).

## Options

1. **Keep `REINDEX` after every load** as a precaution. It costs seconds at this size, but it is a manual step that
   is easy to forget, and it now guards against a bug the version no longer has.
2. **Drop the routine `REINDEX`; check the version instead.** Each Neon load records
   `SELECT extversion FROM pg_extension WHERE extname = 'vector'`. `REINDEX` is used only when that is below 0.8.4
   or the index looks broken (search errors, ANN recall falling in the slice 4 eval).

## Decision

**Option 2.** A Neon load from the snapshots no longer includes a routine `REINDEX`. The load procedure records the
pgvector version instead. If it is below 0.8.4, the ADR 0030 workaround applies again. This supersedes the "Neon"
bullet of ADR 0030 and the related consequence ("Neon lags local by seven patch versions"); the rest of ADR 0030
stands.

## Consequences

- One manual step fewer per Neon load. Deletes still happen only for `REPLACED` filings, and vacuum on 0.8.6 repairs
  the graph.
- Local 0.8.7 and Neon 0.8.6 differ by one patch version. Revisit if an incident or a pgvector release note concerns
  HNSW behaviour between them.
- Lesson recorded: check the installed version in the target database, not a provider's documentation page.
