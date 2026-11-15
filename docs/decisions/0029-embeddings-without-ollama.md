# 0029. Embeddings without Ollama: hashing fake in tests, query replay, committed vector snapshot

- Status: Accepted
- Date: 2026-11-15

## Context

Filing chunks are embedded locally with Ollama `nomic-embed-text` ([ADR 0028](0028-embedding-model.md)). Several
places have no Ollama ([DESIGN 12.1](../DESIGN.md#121-engineering-conventions) profiles,
[14.1](../DESIGN.md#141-where-things-run), [ADR 0003](0003-runtime-github-actions-and-neon.md)):

| Where | Ollama | Research needs |
|---|---|---|
| `local` | yes (Compose) | everything live |
| `cloud` | yes: the app runs locally against Neon | live query embeddings; document vectors in Neon |
| `job` (GitHub Actions) | no | nothing yet (filing ingest is on demand) |
| `test` / CI | no | chunk -> vector -> store -> search in ITs; the retrieval eval from slice 4 |
| `demo` | no (replay, no keys) | document and query vectors without a model |

CI never calls a live model, and recordings replace providers ([ADR 0015](0015-replay-provider.md)).

Ollama embeddings are not guaranteed to be bit-identical across Ollama versions or CPUs. A recall@5 gate computed on
freshly embedded vectors could change without a code change. Rank ties are where this shows.

## Options

**Tests**
1. **Feature-hashing fake `EmbeddingPort`** (test sources only). Words are hashed into 768 dimensions and the vector
   is L2-normalised. It is deterministic, fast and needs no download. Texts that share words come out closer, so
   ordering tests mean something. It is lexical only, so it says nothing about model quality.
2. **Ollama Testcontainer.** The real model, but a ~300 MB pull, a slow `verify`, and vectors that are not bit-stable.
3. **WireMock in every test.** Fixed vectors make search-order tests meaningless.

**Query embeddings outside `local` / `cloud`**
1. **Record and replay**, extending ADR 0015. Recorded query vectors are committed as fixtures. Only recorded
   questions work in `demo`.
2. **Ollama service container** in the workflow and the demo. Any question works, but it means a model pull and a
   model in CI.
3. **Research only in `local` / `cloud`.** No CI retrieval eval and no research in the demo.

**Document vectors outside the local database**
1. **Committed vector snapshot**: one binary float32 file plus an index, in the spirit of
   [ADR 0026](0026-filing-source-snapshot-and-cik.md). It is regenerated only when the model or `chunker_version`
   changes. The same files load Neon, seed the demo and feed the CI eval with no model call. The cost is about 7 MB of
   git history per re-embed.
2. **Re-embed where needed.** Nothing in the repo, but it needs Ollama in CI (slow on a CPU runner) and the gate can
   flap.
3. **Defer to slice 4 (RE2) / M6.**

## Decision

- **Tests: option 1.** `HashingEmbeddingPort` lives in `app/src/test/java` and is wired by a test configuration for
  repository and facade ITs. The Ollama adapter is tested with WireMock on `/api/embed`: valid, wrong dimension and
  timeout responses (slice 3 plan).
- **Query embeddings: option 1, record and replay.**
  - Key: SHA-256 over model name, query prefix and the normalised query (trimmed, whitespace collapsed), with a
    unit separator between parts, as in ADR 0015.
  - Fixtures: `evals/replay/embeddings/*.jsonl`, one line per query (key, model, prefix, query, dimensions, vector).
    Loaded at startup; a duplicate key, a malformed line or a wrong dimension fails startup.
  - Recorded by an explicit local command with Ollama, never in a test. In slice 4 this records the golden-set
    questions.
  - Provider property `briefwise.research.embedding.provider: ollama | replay`. `local` and `cloud` use `ollama`;
    `demo` and the retrieval eval in CI use `replay`. A miss throws `ReplayMissException`; the demo shows which
    questions are available.
- **Document vectors: option 1, committed snapshot.**
  - Location: `data/embeddings/{model}/`, with:
    - `vectors.f32`: little-endian float32, row-major, about 7 MB;
    - `index.json`: `formatVersion`, model, dimensions, document prefix, `chunker_version`, the SHA-256 of
      `vectors.f32`, and one row per chunk (accession, item id, ordinal, SHA-256 of the chunk text).
  - Chunk text is not duplicated. A load re-chunks the filing snapshot (`Chunker` is deterministic) and matches rows
    by text hash. A mismatch (another chunker, an edited filing) fails the load instead of attaching a vector to the
    wrong text.
  - Written by the ingest with `source=edgar` or an explicit export; loaded with
    `briefwise.research.embedding.source: snapshot`. This is how Neon is loaded (G2). `.gitattributes` marks
    `*.f32` binary.
  - Git LFS rejected: one more tool and quota for a few MB.
- `job` needs no embeddings today. If a scheduled step ever does (D1 dedup, M3 briefs), that slice decides.

## Consequences

- `./mvnw verify` needs no model and no download. Search ITs test ranking on lexical-ish vectors, and model quality
  is measured only by the retrieval eval.
- The CI retrieval eval (slice 4, gate per RE2) runs on committed document and query vectors: zero model calls and a
  stable result. Fresh-embedding drift is caught only when the snapshot is regenerated.
- A new golden question needs a local recording step. A model switch regenerates both the snapshot and the query
  recordings, and the index records the model, so a mix is rejected at load.
- `demo` answers only recorded questions. Seeding the demo database from the snapshots is part of M6.
- Each committed re-embed adds about 7 MB to git history. If that grows (model experiments, a larger corpus),
  revisit: float16 storage, or keep only the current snapshot outside git.
