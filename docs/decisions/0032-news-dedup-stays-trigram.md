# 0032. News dedup stays URL hash + trigram; same-event grouping later, at the brief

- Status: Accepted
- Date: 2026-11-15

## Context

[ADR 0009](0009-news-dedup-and-etf-news.md) set D1 to URL hash plus pg_trgm headline similarity >= 0.6 within 48 h
for the same ticker. It was provisional until it could be checked against the hand-labelled sample. Embeddings were
to be considered only if that sample showed a meaningful rate of missed duplicates. The Domain Questions Log
(2026-10-23) noted that same-event stories with reworded headlines score far below 0.6.

Filing embeddings now exist (M2 slice 3, [ADR 0028](0028-embedding-model.md)), so the check was run on 2026-11-15
with `evals/labelling/d1_embedding_similarity.py`:

- **Data:** the labelling CSV (344 Finnhub headlines, git-ignored), all 31 pairs labelled `duplicate_of_id`, and all
  4,155 unlabelled pairs that the dedup rule would compare (shared ticker, published within 48 h).
- **Method:** headline only, pg_trgm-style trigram similarity vs cosine similarity of `nomic-embed-text:v1.5`
  embeddings, with the `clustering: ` and `search_document: ` prefixes.

| Method | Duplicates median (min–max) | Distinct median (max) | At a threshold |
|---|---|---|---|
| Trigram | 0.21 (0.08–0.49) | 0.09 (0.49) | >= 0.6: 0 of 31 duplicates caught |
| nomic `clustering: ` | 0.87 (0.77–0.95) | 0.70 (0.93) | >= 0.90: 10 of 31, 2 false positives; >= 0.85: 19 of 31, 49 false positives |
| nomic `search_document: ` | 0.80 (0.67–0.92) | 0.61 (0.91) | >= 0.85: 9 of 31, 3 false positives |

Some of the highest "distinct" pairs are real same-event pairs that were never labelled (KFC moving from Pepsi to
Coke, P&G Q1 results), so the precision figures are understated. The duplicates the labels hold are mostly
reworded reports of one event: earnings, rating changes, a contract.

Constraints:
- News ingest runs in GitHub Actions + Neon ([ADR 0003](0003-runtime-github-actions-and-neon.md)), and there is no
  Ollama there ([ADR 0029](0029-embeddings-without-ollama.md)).
- ADR 0009 also holds: hiding a genuinely new item is worse than showing a duplicate.

## Options

1. **Keep URL hash + trigram 0.6 (ADR 0009).** It catches re-syndicated copies only, not reworded reports. Same-event
   items are classified separately, which costs fractions of a cent each on Haiku, and can appear twice in a summary.
   Nothing is hidden wrongly, and there is no new infrastructure.
2. **Embedding dedup at ingest, cosine >= 0.90 (`clustering: `).** It catches about a third of the labelled
   duplicates, with a few wrong merges per 4,000 pairs, and a wrongly merged item is never classified or shown.
   It needs an embedding model in the scheduled job: an Ollama service container plus a ~274 MB model pull per run,
   or a hosted, paid model.
3. **Group same-event items where they are shown** (summary / morning brief). Nothing is dropped at ingest, and a
   wrong grouping only puts two items under one point. It needs embeddings where the summary is built, and its own
   design.

## Decision

**Option 1.** D1 stays URL hash + pg_trgm >= 0.6 within 48 h for the same ticker. ADR 0009 is no longer provisional,
and its known limit is stated: it catches re-syndication, not rewording.

No embedding threshold is adopted. On headlines no threshold separates the two groups cleanly, and a wrong merge at
ingest hides news, which ADR 0009 ranks as the worse error. Option 3 is the place to revisit: it goes to M4 (morning
brief), where same-event repetition is what the RM actually sees.

## Consequences

- No code or configuration change. `briefwise.news.dedup.*` keeps 0.6 / 48 h.
- Reworded same-event items keep reaching classification. That costs a few calls a day and is within the
  `news-classification` budget.
- The daily summary may list one event twice. The M4 brief decides on grouping (option 3) and measures it on this
  labelled sample and the script.
- Revisit sooner if duplicate classifications become a visible cost, or if the news pipeline ever runs where an
  embedding model is available.
