# 0036. Hybrid retrieval measured: Postgres full-text + RRF loses to vectors, vector stays the default

- Status: Accepted
- Date: 2026-11-29

## Context

Slice 4 measured vector-only retrieval ([ADR 0035](0035-retrieval-metrics-and-gate.md)): filtered recall@5 0.579 on
the 45-case golden set ([ADR 0034](0034-rag-golden-set.md)). Most misses pull in boilerplate (forward-looking
statements, "About" blocks) or earnings-release headlines instead of the 10-K / 10-Q passage that explains the
number. [DESIGN 8](../DESIGN.md#8-ai-and-engineering-decision-points) plans hybrid retrieval: a keyword (lexical) side
next to the vectors. Keyword search matches exact words such as "Item 1A", "$110 billion" or a product name, which
embeddings tend to blur. [DESIGN 3](../DESIGN.md) keeps one database (Postgres + pgvector + full-text).

H1 had four open parts: the keyword engine, how the two lists are fused, how a question becomes a keyword query,
and how many candidates each side contributes.

Constraint found on 2026-11-29: Neon retired `pg_search` (ParadeDB BM25). New installs were blocked from March 2026
and existing ones on 2026-09-21. Its replacement `lakebase_text` (`lakebase_bm25` index) exists only on Neon.
Local (Docker Compose), Testcontainers and CI use the `pgvector/pgvector` image.

## Options

**Keyword engine**
1. **Postgres full-text search**: a `tsvector` with the `english` config (stemming, stopwords), a GIN index, and
   `ts_rank_cd` (cover density: how many query terms occur and how close together).
   - Built in and identical on local, CI and Neon, with no new dependency.
   - Not BM25: there is no IDF (a rare word weighs the same as a common one), and term frequency does not saturate.
2. **`lakebase_text` BM25 on Neon.**
   - Real BM25.
   - Missing locally and in CI, so the eval would measure another engine than production, unless CI ran on a Neon
     branch (secrets, cost, against [ADR 0035](0035-retrieval-metrics-and-gate.md)'s "cost 0, no secrets").
3. **`pg_textsearch`** (open-source BM25 extension).
   - Needs a custom Postgres image for local and CI, and Neon support is unverified.
   - A new dependency.

**Fusion**
1. **Reciprocal rank fusion (RRF)**: score = Σ 1 / (k + rank) over the lists a chunk appears in, k = 60.
   - Uses only ranks, so a cosine similarity and a `ts_rank_cd` (different scales) never need normalising.
   - No tuning; 60 is the value of the original paper (Cormack et al., 2009) and the common default.
   - Ignores how confident each side is: a weak first place counts as much as a strong one.
2. **Weighted scores**: α · cosine + (1 − α) · normalised keyword score.
   - Can beat RRF when α is tuned.
   - α would be tuned on the same 38 answerable cases it is measured on: overfitting.
3. **Both, the eval decides.** Twice the code and tables for a small dataset.

**Question -> keyword query**
1. **OR of the question's lexemes**: `to_tsvector('english', question)` (stemmed, stopwords dropped), lexemes
   joined by `|`, ranked by `ts_rank_cd`. Any matching word is a candidate and more matching words rank higher,
   which is how BM25-style search behaves.
2. **`websearch_to_tsquery` / `plainto_tsquery`**: built in, but they AND every word, so a full question rarely
   matches any chunk.

**Candidates and filters**
1. **50 per side, filters on both sides**, then RRF, then the top k (at most 20). 50 sits below the HNSW candidate
   list (`ef_search` 100, [ADR 0030](0030-vector-storage.md)).
2. 20 per side: cheaper, but a deep keyword hit has fewer chances to surface.
3. 100 per side: at the `ef_search` limit, for little expected gain.

## Decision

- **Engine:** Postgres full-text search. A generated column `search_text tsvector` = `to_tsvector('english', text)`
  on `research_chunks` (Flyway V20, chunk text only: the header is not stored), with a GIN index. Ranked by
  `ts_rank_cd`; ties are broken by chunk id.
- **Fusion:** RRF with k = 60 (`briefwise.research.search.rrf-k`). Ties are broken by the better single rank, then by
  chunk id. Pure function `HybridRanker` in the domain.
- **Keyword query:** OR of the question's stemmed lexemes. A question made only of stopwords gives no keyword hits,
  and hybrid then returns the vector list.
- **Candidates:** 50 per side (`briefwise.research.search.candidates`). Ticker, form and filing-date filters apply to
  both sides, plus the embedding-model filter. Keyword hits also carry their cosine similarity, so every hit shows
  the same similarity number.
- **Modes:** `VECTOR | KEYWORD | HYBRID`; the default is `briefwise.research.search.mode`. The retrieval eval reports
  all three and gates the configured one.

**Result, 2026-11-29.** Setup: the [ADR 0034](0034-rag-golden-set.md) golden set (45 cases, 38 answerable),
nomic-embed-text v1.5, replayed query vectors, the corpus pinned to 2026-11-15 (110 filings, 2,295 chunks), loaded
fresh into a throwaway database. Cost 0.

| Method | Filter | recall@5 | hit@5 | MRR@10 | nDCG@10 |
|---|---|---|---|---|---|
| **Vector** | filtered | **0.579** | **0.605** | **0.395** | **0.438** |
| Keyword | filtered | 0.184 | 0.184 | 0.124 | 0.167 |
| Hybrid (RRF, k = 60) | filtered | 0.303 | 0.316 | 0.219 | 0.286 |
| Vector | unfiltered | 0.579 | 0.605 | 0.392 | 0.431 |
| Keyword | unfiltered | 0.079 | 0.079 | 0.066 | 0.069 |
| Hybrid (RRF, k = 60) | unfiltered | 0.276 | 0.289 | 0.182 | 0.252 |

**Decision after the eval (yours, 2026-11-29):**
- Vector stays the default (`mode: vector`), and the baseline is unchanged.
- Keyword and hybrid stay available as measured modes: `GET /api/research/search?mode=` and the comparison table of
  every eval run. Slice 6 query rewriting and reranking will be measured against all three.

Why hybrid loses:
- RRF gives both lists the same weight, so a weak keyword list pushes good vector hits out of the top 5.
- The keyword side is weak:
  - Without IDF, words that occur everywhere ("Apple", "product", "fiscal", "year") weigh as much as rare ones. So
    the forward-looking-statement blocks of earnings releases, which repeat them, rank first (case aapl-01:
    `ts_rank_cd` 2.4 for boilerplate). With the ticker filter on, the company name is in every chunk and says
    nothing.
  - The golden questions are paraphrases by construction (the ADR 0034 no-copy rule), so exact-word overlap is rare.
    RMs paraphrase too, so this part is realistic, not just an artefact of the eval.

## Consequences

- One engine everywhere: the CI eval measures what Neon runs. No extension, no new dependency.
- No IDF, and it showed (above). Options to revisit, each measured against the vector baseline:
  - drop the lexemes of the filtered company's name from the keyword query (slice 6 rewriting knows the tickers);
  - weighted RRF with a keyword weight below 1 (one parameter, overfitting risk on 38 cases);
  - true BM25 (`lakebase_text`) with a Neon-specific test, accepting that CI cannot measure it.
- The eval now runs every case in three methods (about 3× the searches, still seconds) and reports all of them;
  `latest.json` gains `method` and `comparison`. A baseline without `method` counts as `VECTOR`.
- The generated column is filled by Postgres on insert, so ingest and the vector snapshots are unchanged.
  Changing the text config means a migration.
- RRF has no free parameter to overfit, but it cannot learn that one side is better. Weighted fusion stays an option
  if the eval shows one side clearly dominating.
- Found on the same run: two fresh loads of the same snapshot can build slightly different HNSW graphs (pgvector
  picks node levels at random). In unanswerable case none-03 the index missed the exact rank-5 chunk (similarity
  0.6209 vs 0.6208), so ANN recall@5 is 0.996 instead of 1.000; no gated number moved. This contradicts the
  "identical loads" finding behind [ADR 0035](0035-retrieval-metrics-and-gate.md). Logged in the PLANNING Domain
  Questions Log; revisit (gate on the exact scan, or a higher `ef_search` in the eval) if a CI run ever flips on a
  boundary case.
- The embedding model comparison (ADR 0028) is still open. If the model changes, the three-mode comparison is re-run
  (cost 0).
