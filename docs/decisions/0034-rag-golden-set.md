# 0034. RAG golden set: filing questions in RM phrasing, span anchors, Claude-drafted and reviewed

- Status: Accepted
- Date: 2026-11-28

## Context

M2 needs a fixed set of questions to measure retrieval against: the vector baseline in slice 4, and later hybrid
search, rewriting and reranking (slices 5–6) and the cited answer (slice 9). [DESIGN 10](../DESIGN.md#10-evaluation-strategy)
plans `evals/rag_golden.json` with 40–50 questions and their expected sources, measured by recall@5.

The corpus is the G1 filing set: 110 filings of 9 held companies, 204 sections, 2,295 chunks of up to 512 tokens
([ADR 0025](0025-filing-corpus.md), [ADR 0027](0027-filing-chunking.md)). In slice 4 search covers filings only.
News reaches the answer in slice 7 as supplied facts, not as retrieved passages.

Four questions had to be settled before writing a single case:
- **Composition.** Which kinds of question, and how many of each.
- **What counts as a hit.** Chunk ids change on every re-chunking, so they cannot serve as labels.
- **Drafting bias.** Claude drafts the cases after reading the filing text, and drafted questions tend to reuse the
  filing's wording. That inflates lexical and keyword recall, which would make the slice 5 hybrid search look better
  than it is.
- **Who labels.** There is no domain expert, as in [ADR 0010](0010-golden-set-labelling.md).

## Options

**Composition**
1. **Filings only, about 45 cases.**
   - About 32 single-ticker answerable cases, about 6 multi-ticker cases (e.g. comparing two companies' risk factors)
     and about 7 unanswerable cases (a fact not in the corpus, a forecast).
   - Matches what slice 4 can search, and the set can be committed in plain text because filings are public.
2. **Filings plus synthetic news.** Needs a news retrieval path that slice 4 does not build, so those cases would sit
   unused until slice 7.
3. **A smaller first set of about 25 cases.** Quicker to draft and review, but noisier: one question moves recall by
   4 pp.

**Anchors**
1. **Accession + item + verbatim span.**
   - A retrieved chunk is relevant if it contains the span after normalisation.
   - Robust to re-chunking as long as the span fits inside one chunk.
   - A case has 1–3 anchors, and any of them counts.
2. **Accession + item only.** Easy to label, but some sections have hundreds of chunks (JPM 10-K Item 1A is
   112K characters), so a "hit" means almost nothing.
3. **Chunk ids.** Break on every chunker change.

**Drafting**
1. **RM phrasing plus a no-copy rule.** A question must not contain any run of 4 or more words taken from its anchor
   span, and a test checks this.
2. **Free phrasing.** Simpler, but biased toward keyword search.

## Decision

- **Composition: option 1.**
  - About 45 cases: about 32 `ANSWERABLE`, about 6 `MULTI_TICKER`, about 7 `UNANSWERABLE`.
  - Filings only. News questions come in slice 7 or 9, built on synthetic news.
- **Format** of `evals/rag_golden.json`:
  - top level: `formatVersion` (1) and `cases[]`;
  - each case: `id`, `question`, `kind`, `tickers[]`, `anchors[]` of `{accessionNo, itemId, span}`, and `note`;
  - unanswerable cases have no anchors.
- **Anchors: option 1.**
  - Normalisation: NFC, whitespace collapsed, case kept.
  - A span is short (about 8–40 words) so that it fits in one chunk. ADR 0027's 64-token overlap makes a span that
    falls on a chunk boundary rare.
  - At eval time an anchor that matches no stored chunk is a data error and fails the run. It is never counted as a
    miss.
- **Drafting: option 1.**
  - Questions are phrased the way an RM would ask: "why did JPM's credit costs go up?", not the filing's sentence.
  - `RagGoldenSetTest` checks the rules on every build:
    - every span is found in its snapshot section (`data/filings/`);
    - no run of 4 or more words is copied from a span into its question;
    - ids are unique;
    - the counts per kind are as above;
    - unanswerable cases have no anchors.
- **Labelling:**
  - Claude drafts every case from the filing snapshot text, before any search code exists. No retrieval output is
    seen while drafting.
  - The maintainer reviews a sample of about 15 cases: the question is fair, the anchor answers it, and no better
    anchor is missing. The sample size and agreement rate are recorded in `evals/labelling/README.md`.
  - The [DESIGN 10](../DESIGN.md#10-evaluation-strategy) caveat applies: Claude-drafted labels can share the biases
    of a Claude model, and the README says so.
- Committed in plain text. Filings are public, so the gpg path of [ADR 0018](0018-classification-eval.md) is not
  needed.
- **Anchors of one company are alternatives** (decided 2026-11-28, after the first run). Any one of them answers the
  question for that company.
  - Every company a case is about forms one required group, and the metrics score groups ([ADR 0035](0035-retrieval-metrics-and-gate.md)).
  - At most 3 anchors per company, and every ticker of a case has at least one (`RagGoldenSetTest`).
  - Without this rule, adding an equally valid passage from another filing would lower recall.
- **Pooling** (decided 2026-11-28): the first exception to "never edited after looking at search results".
  - **What was done:** the top 5 of every filtered miss (23 cases, 114 passages) were judged. 12 passages that answer
    the question as well as the original anchor were proposed and accepted by the maintainer as extra anchors in
    10 cases. Typical example: the same figure in the earnings release and in the 10-Q.
  - **Notes:** each such case's `note` says "pooled 2026-11-28". The provenance is in `evals/labelling/README.md`.
  - **Pooling bias:** only passages some system retrieved were judged. A later system that finds another valid
    passage is still counted wrong.
  - **When to repeat:** the same pooling, with the same judging rule, is repeated with the slice 5 hybrid results
    before vector and hybrid are compared.

## Consequences

- The retrieval eval needs no model and no secret: golden set, filing snapshot and vector snapshot are all in the
  repo, and query vectors are replayed ([ADR 0029](0029-embeddings-without-ollama.md)).
- A new question needs a local recording step for its query embedding.
- A re-chunking can only break an anchor whose span crosses a chunk boundary. That shows up as a failed run, not as
  a silently lower recall.
- Missing anchors (a second passage that also answers the question) count against recall. The review checks for
  them, and a case can carry up to 3 anchors.
- Unanswerable cases do not count in retrieval recall. They become the "I don't know" cases of the slice 9 answer
  eval.
- The `new-eval-case` skill gets a RAG section (anchors, span rules, re-recording).
- Revisit when news questions are added (slice 7/9) or when the corpus grows beyond the 9 held companies.
