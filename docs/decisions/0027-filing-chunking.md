# 0027. Filing chunking: section-bounded recursive split, 512 tokens, metadata header

- Status: Accepted
- Date: 2026-11-15

## Context

M2 slice 3 embeds the filing sections stored in slice 2 ([ADR 0025](0025-filing-corpus.md)) so that slice 4 can
retrieve passages by meaning. A section is too coarse to be one vector, and the embedding model has an input limit,
so sections are cut into chunks first. DESIGN 8 "Filing chunking" lists fixed size with overlap, by 10-K section, or
hybrid, and proposes "by section + size limit", to be judged by recall@k and citation correctness
([DESIGN 8](../DESIGN.md#8-ai-and-engineering-decision-points), [10](../DESIGN.md#10-evaluation-strategy)).

Corpus measured on `data/filings/` (2026-11-15, extractor `html-2/sections-2`):

- 204 sections, 3.97 M characters. Section length median 3.4 K, p75 34 K, max 159 K characters (MSFT EX-99.1);
  29 sections are at most 500 characters (mostly 8-K boilerplate such as "see Exhibit 99.1").
- Prose lines (paragraphs) median 116, p99 1,924, max 5,952 characters; 118 paragraphs are over 2,000 characters,
  so paragraph boundaries alone do not bound a chunk.
- Table rows (`cell | cell`) are 0.49 M characters (about 12 %), median 54 characters per row.
- Estimated chunk count (4 characters per token, 12 % overlap): about 4,500 at 256 tokens, 2,300 at 512 and 1,200 at
  1,024. All fit Neon's 0.5 GB with room to spare.

A citation in slice 7 names `accession + item`. A chunk that crosses a section boundary would make that citation
partly wrong.

## Options

**Split strategy**
1. **Fixed size with overlap.** Simplest. Cuts mid-sentence and crosses Item boundaries, which breaks
   `accession + item` citations.
2. **Section-bounded, recursive** (DESIGN proposal): never cross a section; inside a section split at paragraphs,
   then sentences, a hard token cut only as a last resort. Citations stay exact, but this is more code than option 1.

**Size and overlap**
1. **256 tokens, ~32 overlap.** One narrow topic per vector, precise hits. Little context per chunk, so more chunks
   per answer; ~4,500 chunks.
2. **512 tokens, ~64 overlap.** A common starting point: mostly one topic, enough context for an answer;
   ~2,300 chunks.
3. **1,024 tokens, ~128 overlap.** More context, but vectors average several topics, and prompts in slice 7 grow
   (cost).

Overlap keeps a sentence on a boundary findable from both sides. The cost is that neighbouring chunks can both
appear in the top 5 and take room from other sources.

**Token counting**
1. **jtokkit** (`cl100k_base` BPE). It is already on the classpath through `spring-ai-client-chat`; declaring it
   adds no jar. It is close for prose. It is not the tokenizer of the embedding model (nomic uses BERT WordPiece), so
   it stays an approximation, worst on numbers and tables.
2. **Characters / 4.** No dependency, error around ±20 %.

With either option, the safety margin below the embedding model's real input limit matters more than the exact
count. Ollama `/api/embed` may truncate long input silently, and its default context can be smaller than the
model's advertised one; checked in V1.

**Contextual header**
1. **Static metadata header**, e.g. `AAPL | 10-K | 2026-10-31 | Item 1A Risk Factors`, added to the text that is
   embedded. Zero cost. A passage like "Revenue declined 4 %" then carries whose revenue and which period.
2. **No header.** Simplest; chunks lose company and period.
3. **LLM-generated context per chunk** (Anthropic "Contextual Retrieval"). Better context, but about 2,300 paid LLM
   calls per full ingest, against the 5 CHF/month budget. A later experiment if the eval shows a need.

## Decision

- **Strategy:** section-bounded recursive split (option 2). A chunk never crosses a section. Inside a section the
  split goes paragraph (line) -> sentence (JDK `BreakIterator`, no dependency) -> hard token cut. A table row is never
  cut; the table header row is not repeated in later chunks.
- **Size:** target and maximum **512 tokens per chunk, header included**. The body budget is 512 minus the header's
  tokens.
- **Overlap:** about **64 tokens**, made of whole trailing sentences of the previous chunk (none if the last sentence
  alone is longer). A hard cut overlaps by 64 tokens.
- **Minimum:** a section shorter than the budget is one chunk and is never merged with a neighbour (that would break
  its citation). A trailing remainder under **100 tokens** is merged into the previous chunk, which may then go up to
  100 tokens over the target.
- **Token counting:** jtokkit, `cl100k_base`, declared explicitly in `app/pom.xml` (approved 2026-11-15; version
  aligned with Spring AI 2.0.2, 1.1.0 today, checked when added). It sits behind a domain port `TokenCounter`, so
  `Chunker` stays pure; the jtokkit adapter lives in `research/infrastructure`.
- **Header:** static metadata header (option 1): ticker, form, filing date, item id and title. It is built at embed
  time and not stored in the chunk's `text`, which stays the clean passage that a citation quotes.
- **Versioning:** each chunk stores `chunker_version`, including the parameters (e.g. `chunks-1/512-64-100`).
  Changing the strategy or a parameter means re-chunking and re-embedding, and the version shows which chunks are
  stale. Size, overlap and minimum are properties under `briefwise.research.chunking`.

## Consequences

- Citations stay exact (`accession + item`), and the RE1 golden set anchors (accession + item + quoted span) resolve
  to chunks inside one section.
- About 2,300 chunks. Their embeddings are computed locally at no cost; storage is sized in V3.
- jtokkit becomes a direct dependency. If Spring AI drops it, we keep it pinned ourselves.
- The counts are approximate for the embedding model. V1 must confirm the real input limit and the truncation
  behaviour, and keep 512 tokens well below that limit.
- Known weaknesses: a long table split across chunks loses its header row in later chunks, and overlapping
  neighbours may crowd the top 5. Both are checked by the retrieval eval (slice 4, recall@5). Revisit size, overlap
  or table handling if the misses point there; an LLM context header is a later experiment.
