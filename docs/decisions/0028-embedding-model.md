# 0028. Embedding model: Ollama nomic-embed-text v1.5, local models compared in slice 4

- Status: Accepted
- Date: 2026-11-15

## Context

M2 slice 3 embeds filing chunks of up to 512 tokens, header included ([ADR 0027](0027-filing-chunking.md)), about
2,300 chunks. DESIGN 8 "Embedding model" proposes Ollama locally (e.g. `nomic-embed-text`) at zero cost, to be judged
by recall@k on `rag_golden.json`, with general vs finance models as an experiment
([DESIGN 8](../DESIGN.md#8-ai-and-engineering-decision-points)). The finance comparison stays in slice 9.

Facts checked 2026-11-15 on ollama.com (library and `/api/embed` reference), the Hugging Face model cards and the
Spring AI 2.0.2 Ollama embeddings reference:

- `/api/embed` takes `input` as a string or an array, `truncate` (default `true`: "truncate inputs that exceed the
  context window. If false, returns an error"), `dimensions`, `keep_alive` and `options` (`num_ctx`). It returns
  `embeddings` and `prompt_eval_count` (input tokens, counted by the model's own tokenizer). No warning is documented
  when input is truncated.
- Spring AI: `spring.ai.model.embedding=ollama`, `spring.ai.ollama.embedding.options.model` (the default is
  `mxbai-embed-large`, so the model must be set explicitly), `truncate` (default `true`), `num-ctx` (default 2048).
- `mxbai-embed-large`, `nomic-embed-text-v2-moe` and `granite-embedding` have a 512-token limit. A 512-token chunk
  plus a prefix would sit at that limit.

## Options

1. **`nomic-embed-text` v1.5** (DESIGN proposal). 137M parameters, 274 MB, 768 dimensions (Matryoshka down to 64),
   8,192 tokens in the model (2K context in the Ollama tag). Task prefixes are required on both sides:
   `search_document: ` and `search_query: `. Apache 2.0. Two years old, 98 M pulls. The card gives overall MTEB 62.28
   but no retrieval subset. It is the smallest and fastest on CPU.
2. **`embeddinggemma-2`.** 270M text backbone, 768 dimensions (Matryoshka 512 / 256 / 128), 8,192 tokens (the Ollama
   tag page says 256K, which is inconsistent). Document format `title: {title} | text: {content}`, which fits the
   metadata header of ADR 0027; query format `task: search result | query: `. MTEB eng v2 68.46. It is one month old
   in Ollama (164 K pulls). Apache 2.0 in the metadata, although the license page is named for Gemma.
3. **`qwen3-embedding:0.6b`.** 0.6B parameters, 639 MB, 1,024 dimensions (Matryoshka 32–1,024), 32K context. Only
   queries get an instruction (`Instruct: {task}\nQuery:`); documents are embedded as they are. MTEB eng v2 70.70,
   retrieval 61.83. Apache 2.0. About 2.3 times the size of nomic, so slower on CPU.
4. **Hosted models** (OpenAI `text-embedding-3-small`, Voyage finance). Better or domain-tuned quality, but each
   ingest and every query is paid and needs a key. This is the slice 9 experiment.

The cards report different metrics, so they cannot be compared directly, and none reports on SEC filings. All
local options cost 0, and `embedding_model` is stored per chunk (V3), so switching means one free local re-embed.

**Logging**
1. **Every embedding call in `ai_generation_log`.** Uniform with LLM calls. But an ingest writes about 2,300 rows
   that repeat the chunk text already stored in `research_chunks`.
2. **Query embeddings per call; ingest as run metrics.** Queries (slice 4+) are the user-facing calls whose latency
   matters. An ingest reports chunk count, tokens (`prompt_eval_count`), latency and model in its job step.
3. **Not logged.** No view of volume or latency.

## Decision

- **Model:** `nomic-embed-text` v1.5 via Ollama (option 1), 768 dimensions (native, no Matryoshka cut). It is the
  baseline for slice 4.
- **Comparison:** in slice 4, after the vector baseline, `embeddinggemma-2` and `qwen3-embedding:0.6b` are embedded
  into a throwaway database and compared on recall@5 against the same golden set. The cost is 0, plus re-embed time.
  If one wins clearly, a new ADR switches the model.
- **Prefixes:** configured next to the model name in `application.yml` (`briefwise.research.embedding.document-prefix`
  `search_document: `, `query-prefix` `search_query: `). Code never names a model or its prefixes. The document
  text that gets embedded is prefix + ADR 0027 header + chunk text.
- **Truncation:** `truncate: false`. An input over the context window fails the chunk instead of producing a vector
  that silently misses its tail. The adapter also compares `prompt_eval_count` with the jtokkit estimate and logs a
  warning when the model count exceeds the 512 budget.
- **Logging:** option 2. Document embeddings during ingest are not logged per call. The ingest step reports
  chunks, embedded tokens, batches, latency and model. Query embeddings (slice 4+) go to `ai_generation_log` per call,
  with cost 0 and `prompt_version` naming the query prefix. Every embedding batch, document or query, still passes
  its `TokenCount` to `AiopsFacade.checkAndRecordUsage()` (cost 0 for a local model), so a later hosted model is
  budget-gated without new code.

## Consequences

- Embedding costs 0, locally and offline, and runs on CPU. Ingest time is measured at the first full ingest.
- Ollama must be running, with `nomic-embed-text` pulled. It is not pulled automatically
  (`pull-model-strategy: never` stays), and the README gets a pull step.
- The query side in Neon / `cloud` needs an embedding without Ollama: V2 decides how.
- A model switch re-embeds the whole corpus, and stored vectors from different models are never mixed (V3).
- A truncation error shows up as a failed chunk in the ingest report. If it happens, ADR 0027's budget or the
  header is wrong.
- Revisit after the slice 4 comparison, and again in slice 9 against hosted / finance models.
