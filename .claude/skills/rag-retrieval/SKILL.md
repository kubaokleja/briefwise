---
name: rag-retrieval
description: Use when changing how Briefwise finds or uses passages for a cited answer (e.g. "add a reranker", "try hybrid search again", "change chunk size", "new embedding model", "add a filter", "index another document type", "add a source type to the answer", "tune the answer prompt"). Covers the decision points, the shared retriever, the snapshots and recordings that keep evals free, the retrieval eval gate, the answer side (numbered sources, quote grounding, claim validation) and the paid answer eval. Pattern first implemented by hand in the research context (ADR 0027-0040).
---

# RAG retrieval and cited answers

Reference implementation: the `research` context, M2 slices 1-9 (ADR 0027 chunking, 0028/0029 embeddings, 0030
pgvector, 0034/0035 golden set and gate, 0036 hybrid, 0037 rewriting, 0038 cited answer, 0040 answer eval).
Copy its shape. Golden-set work (new questions, anchors) is the `new-eval-case` skill; a new LLM call is the
`llm-adapter` skill.

## Decide first (ask me; each is a DESIGN 8 decision point and gets an ADR)

1. **What changes:** chunking, embedding model, search mode (vector / keyword / hybrid / reranker), candidate
   count or k, filters, query rewriting, a similarity threshold, or what the answer step sees.
2. **The measurement:** which retrieval metric must move (gated: filtered recall@5; also MRR@10, nDCG@10) and,
   if the answer changes, which answer floor. State the expected effect before running anything.
3. **Upper-bound risk:** a rule written with the golden questions in view (aliases, period phrases) overfits; say
   so in the ADR, or add held-out cases first.
4. **Cost:** retrieval evals are free; anything that re-embeds needs Ollama locally; the answer eval is paid
   (Batch API, about 0.15 USD) and needs my approval per run.

## Retrieval side

1. **One retriever for users and the eval.** `application/ChunkRetriever` runs every mode. The search service
   and `RetrievalEvalService` both call it, so the eval measures exactly what users get. Never add a code path
   that only the eval or only production takes.
2. **Ports, not SQL in services.** Candidate lists come from `domain/port/ChunkSearch`
   (`JdbcChunkSearch`: cosine via the HNSW index, full text via the `search_text` GIN column). Fusion and ranking
   are pure domain functions (`HybridRanker`), unit-tested with hand-computed ranks. Ties break by chunk id.
3. **Filters apply to every side** (ticker, form, filing date, embedding model). A rewrite only adds filters, so one
   query vector serves both; if the narrowed query finds nothing, the original runs (`fellBack`).
4. **Settings in YAML** under `briefwise.research.search.*` / `rewrite.*`, with the ADR and the measured result in
   a comment. The default mode is the gated one.
5. **Chunking or model changes** bump the chunker version / model name; chunks and vectors of the old version are
   replaced, never mixed (search filters on the model). Re-embed locally with Ollama
   (`--briefwise.research.embedding.source=ollama`), which rewrites the snapshot `data/embeddings/`; record new
   query vectors with `--briefwise.job=record-query-embeddings` (`evals/replay/embeddings/`). Commit both: CI has no
   embedding model.

## Answer side

1. **Numbered, typed sources.** `ResearchSources` gives every passage an id (`M1`, `N1..N3`, `F1..F5`); the prompt
   renders `<passage id type source>` inside a `<data>` block after `compliance.screenUntrustedContent`. A new
   source type gets an id prefix, a `type`, and a nullable `url` for the UI.
2. **Claims, not prose.** Structured output: claims with `sourceIds` and a verbatim `quote`. `AnswerValidator`
   drops a claim whose ids were not supplied, whose quote is short or not found (`Grounding.normaliseQuote`), or
   whose numbers are not in its sources. The UI highlight mirrors the same normalisation (`ui/src/lib/research.ts`):
   change both together.
3. **"I don't know" is an empty claims list**, plus code gates before the call (no hits, budget). Confidence is
   derived from similarity and kept claims, never self-reported.
4. **Prompt changes** follow `llm-adapter`: new version in `prompt.properties`, new SHA-256, then the answer eval.

## Evals and gate

- **Retrieval** (`research-retrieval-eval`, `rag-eval.yml`, free): load a throwaway pgvector with the `eval` profile
  (`filing-ingest` pins the corpus), run, compare all modes and rewrite settings in `latest.md`. `PASSED` needs
  filtered recall@5 >= baseline. Copy `latest.json` to `baseline.json` only when the change is meant to raise the bar
  (or with `accept-new-baseline` for a changed golden set). Two fresh loads can differ slightly (HNSW graph, ties).
- **Answer** (`research-answer-eval`, `rag-answer-eval.yml`, paid, Batch API): floors in
  `briefwise.research.eval.answer.*` change only by ADR. Judge floors gate only while `calibration/` holds labels
  for the current judge prompt version with kappa >= 0.6. A new judge version needs new labels (blind sheet
  `latest-claims.csv`; never show the judge verdicts to the labeller).
- Read the misses and the judge reasons, not just the averages, before deciding the next change.

## Tests

- Domain: ranker, rewriter, validator, grounding, metrics, gate: plain unit tests with hand-computed values.
- `JdbcChunkSearchIT` (Testcontainers pgvector): filters, order, ties, model filter, keyword stopwords.
- Answer adapter: WireMock recordings (valid, malformed, fabricated id, empty); replay IT with `on-miss: fail`.
- Eval services: Mockito on ports; batch adapters: WireMock. Never a live model in tests.

## Verify

`./mvnw verify` in `app/`; for UI changes `ui-verify`. Results tables into the ADR (dataset, metric, result,
date) and the `evals/results/*/README.md`. Tick PLANNING.
