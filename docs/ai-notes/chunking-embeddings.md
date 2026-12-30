# Chunking and embeddings: SEC filings

**Problem:** a filing section can be 159,000 characters. It is too big for one vector and for a prompt, and a chunk
that crosses a section would give a wrong citation.

**What we use:** split inside a section only, at paragraphs, then sentences; 512 tokens with 64 overlap, tail under
100 merged; a free header (ticker, form, date, item) added before embedding. Embeddings:
`nomic-embed-text` v1.5 (768 dimensions, local Ollama, with its document and query prefixes), stored in pgvector with
an HNSW index and cosine distance. Vectors are committed, so CI needs no model. 2,295 chunks from 110 filings.
Classes: [Chunker](../../app/src/main/java/com/briefwise/research/domain/model/Chunker.java),
[SnapshotDocumentEmbedder](../../app/src/main/java/com/briefwise/research/infrastructure/snapshot/SnapshotDocumentEmbedder.java). ADRs:
[0027](../decisions/0027-filing-chunking.md), [0028](../decisions/0028-embedding-model.md),
[0030](../decisions/0030-vector-storage.md), [0041](../decisions/0041-embedding-model-comparison-keep-nomic.md).

**Why this one:** nomic was kept after a comparison (filtered recall@5): nomic 0.579, embeddinggemma 0.618, qwen3
0.592. The best gain, 0.039, is about 1.5 of 38 questions, inside the noise, and ingest took twice as long.

**Alternatives:**
- 256 or 1,024 tokens: smaller for pinpoint facts, larger when answers need more context. Neither was measured.
- LLM-written context per chunk ("contextual retrieval"): better if chunks lack context; about 2,300 paid calls.
- A hosted or finance embedding model: possibly better quality; paid and sends text out. Not measured.

**Result:** filtered recall@5 0.579 for plain vector search (0.632 with query rewriting). HNSW finds the same top 5
as exact search (ANN recall 0.996 to 1.000). Ingest about 74 minutes on a laptop CPU, cost 0. Effect of chunk size or
header: not measured.

**Known weakness:** misses often return the opening block of an earnings release instead of the passage with the
explanation: for "P&G's like-for-like revenue growth" (`pg-01`) the top hits are other chunks of the same release.
A long table split across chunks also loses its header row.

**In production:** a measured chunking experiment on held-out questions, table-aware parsing, an embedding service
with a data agreement, and a re-embedding plan when the model changes (suggestion).

**Interview questions:**
1. *Why overlap?* A sentence on a boundary stays findable from both sides.
2. *Why cosine?* It is correct whether or not the vectors are normalised.
3. *What happens on a model change?* Everything is re-embedded; vectors of two models are never mixed, and search
   filters on the model name.
