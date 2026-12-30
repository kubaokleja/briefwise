# Vector, keyword, hybrid and query rewriting: filing search

**Problem:** the answer can only be as good as the 5 passages found. "Why did it fall last quarter?" must find the
right company and the right period.

**What we use:** vector search (top 5), after deterministic query rewriting: company names become ticker filters and
phrases like "last quarter" become a filing-date window, using each company's fiscal calendar. If the narrowed search
finds nothing, the original runs. Keyword (Postgres full-text) and hybrid (reciprocal rank fusion) exist only as
measured modes. Classes: [ChunkRetriever](../../app/src/main/java/com/briefwise/research/application/ChunkRetriever.java),
[HybridRanker](../../app/src/main/java/com/briefwise/research/domain/model/HybridRanker.java). ADRs:
[0035](../decisions/0035-retrieval-metrics-and-gate.md), [0036](../decisions/0036-hybrid-retrieval.md),
[0037](../decisions/0037-deterministic-query-rewriting.md).

**Why this one:** measured on 38 answerable questions, filtered recall@5:

| Method | Rewrite off | Rewrite on |
|---|---|---|
| Vector | 0.579 | **0.632** |
| Hybrid | 0.329 | 0.487 |
| Keyword | 0.184 | 0.316 |

(Off values are from the 2026-11-30 run; hybrid was 0.303 on the first run, because ties break by random chunk ids.)

**Alternatives:**
- True BM25: would weigh rare words more; better for exact terms. Not available in the same engine locally and on Neon.
- An LLM rewriter: handles any wording; costs a call and needs recordings.
- A reranker: better when the right passage is found but ranked 6 to 20. Too few such misses so far.

**Result:** recall@5 0.632, MRR@10 0.472, cost 0. Latency: not measured. The gate
([rag-eval.yml](../../.github/workflows/rag-eval.yml)) requires recall@5 not to fall.

**Known weakness:** hybrid lost because Postgres full-text has no IDF, so "Apple", "product", "fiscal" count like rare
words and boilerplate wins (`aapl-01`). About a third of the questions still miss. The rewrite rules were written
while looking at the golden questions, so the gain is an upper bound.

**In production:** held-out questions from real RMs, BM25, a reranker if ranks justify it, and logging of queries
that find nothing (suggestion).

**Interview questions:**
1. *Why did hybrid lose when it usually helps?* RRF gave a weak keyword list the same weight as a good vector list.
2. *What is recall@5 here?* The share of the case's companies with a correct passage in the top 5.
3. *Why rules instead of an LLM to rewrite?* Free, instant, repeatable; a missed phrase only loses the gain.
