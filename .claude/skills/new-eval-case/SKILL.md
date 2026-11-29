---
name: new-eval-case
description: Use when adding or correcting labelled cases in a Briefwise eval golden set (e.g. "add NEGATIVE examples to the classification eval", "fix the label of row X", "grow the golden set", "add a question to rag_golden.json", "add an anchor to a RAG case"). Covers labelling before model or retrieval output, the golden / few-shot split, the leakage checks, the encrypted golden file, RAG span anchors and pooling, re-recording query embeddings and when to re-baseline. Pattern first implemented by hand for the news classification eval (ADR 0010, ADR 0018) and the RAG retrieval eval (ADR 0034, ADR 0035).
---

# New eval case

Reference: news classification golden set (`evals/labelling/`, `evals/sentiment_golden.csv.gpg`,
[ADR 0010](../../../docs/decisions/0010-golden-set-labelling.md), [ADR 0018](../../../docs/decisions/0018-classification-eval.md)).
Label definitions live in `evals/labelling/README.md`; do not restate them here.

## Rules

- **Label before the model answers.** Never look up what the classifier said for a row before labelling it; never
  copy a model answer into a label. If Claude drafts labels, record that in the provenance section of the README
  and have the maintainer spot-check them.
- **Golden and few-shot never mix.** A row's `split` is fixed once written. Prompt examples come only from the
  `fewshot` split or are synthetic; a golden headline must never appear in a prompt (`build_golden.py` and the
  batch adapter both refuse it).
- **No news text in git.** The labelling CSVs and `evals/sentiment_golden.csv` are git-ignored (Finnhub licence);
  only the `.gpg` copy and metrics are committed.
- **Keep the `sample` honest.** `random` rows come from the random export; oversampled rows are `company` (or a new
  value named in the README). Metrics on `random` rows alone must stay meaningful.

## Steps

1. Get the clear files: `bash evals/scripts/decrypt-golden.sh` (needs `EVAL_DATA_PASSPHRASE`); the source of truth
   for labels is `evals/labelling/headlines_to_label.csv` (local, git-ignored).
2. Add or fix rows there: new rows via the export / `append_company_sample.py` flow in the labelling README; fill
   `sentiment`, `relevance`, `event_type`, `notes`. Aim at thin classes (NEGATIVE, HIGH, rare event types).
3. Rebuild and check: `python evals/labelling/build_golden.py evals/labelling/headlines_to_label.csv
   prompts/news-classification/system.md evals/sentiment_golden.csv` (repairs mojibake, validates labels, leakage).
4. Encrypt: `bash evals/scripts/encrypt-golden.sh`; commit only `evals/sentiment_golden.csv.gpg` plus the README
   provenance line (date, how many rows, who labelled, agreement on a spot-check).
5. Re-baseline: the golden set changed, so the old baseline is not comparable. Run the eval
   (`evals/results/news-classification/README.md`), then copy `latest.json` to `baseline.json` in the same PR and
   say so in the commit message. Never re-baseline to make a regressed prompt pass.
6. If the class counts moved a lot, check whether the 3 pp gate still fits the noise (ADR 0018 consequences).

## RAG retrieval golden set

Reference: `evals/rag_golden.json` ([ADR 0034](../../../docs/decisions/0034-rag-golden-set.md)), metrics and gate
([ADR 0035](../../../docs/decisions/0035-retrieval-metrics-and-gate.md)), workflow `.github/workflows/rag-eval.yml`.
Format, rules and provenance live in the RAG section of `evals/labelling/README.md`; metric definitions in
`evals/results/research-retrieval/README.md`. Filings are public: the set is plain JSON, no gpg step.

### Rules

- **A case:** `id`, `question`, `kind` (`ANSWERABLE` one ticker, `MULTI_TICKER` 2+ tickers each covered,
  `UNANSWERABLE` no anchors), `tickers[]`, `anchors[]` of `{accessionNo, itemId, span}`, `note`.
- **Spans are verbatim.** Copied from the section in `data/filings/{TICKER}/{accession}.json`; compared after NFC
  and whitespace collapsing, case kept; 8–40 words so the span fits in one 512-token chunk. An anchor that matches no
  stored chunk fails the eval run (data error, never a miss).
- **No copying into the question.** RM phrasing; no run of 4+ words from its span (lower-case, letters and digits).
- **Anchors of one company are alternatives.** Any one answers the case for that company; 1–3 per company, every
  ticker has at least one, an anchor's ticker is in `tickers`. recall@5 is the share of the case's companies covered
  in the top 5, so adding an equally valid passage never lowers recall.
- **Unanswerable cases** (forecasts, recommendation requests, facts or companies not in the corpus) have no anchors
  and do not count in recall; the report lists their top-1 similarity next to the answerable ones. Check by text
  search that the fact really is absent.
- **Label before retrieval output.** Write the case from the snapshot text, not from search results. The only
  exception is **pooling**: the top 5 of every filtered miss are judged, and a passage that answers as well as the
  anchor becomes an extra anchor after the maintainer accepts it; the case `note` says "pooled YYYY-MM-DD". Pooling
  bias: only passages some system retrieved get judged, so repeat it with the same rule for each new retrieval
  system before comparing (slice 5 hybrid).
- `RagGoldenSetTest` checks schema, unique ids, counts per kind, spans found in their snapshot section, the no-copy
  rule and the anchor rules on every build. Changing the counts per kind means changing that test: ask first.

### Steps

1. Draft or fix the case in `evals/rag_golden.json`; run `RagGoldenSetTest`.
2. Record the provenance in the RAG section of `evals/labelling/README.md` (date, cases, who drafted, review sample
   and agreement, pooling).
3. **Re-record query embeddings** for a new or reworded question: with Ollama running and the embedding model
   pulled, `local` profile without `eval`, run job `record-query-embeddings`. Only unrecorded questions are embedded;
   `evals/replay/embeddings/{model}.jsonl` is rewritten. Commit it with the case. A question without a recording is a
   replay miss and fails the eval.
4. **Re-baseline:** any change to the golden file changes its SHA-256, so the next run is `NOT_COMPARABLE`. Load the
   database with `filing-ingest` and run `research-retrieval-eval` (profiles `local,job,eval`) with
   `--briefwise.research.eval.accept-new-baseline=true`, or the `rag-eval.yml` `workflow_dispatch` with
   `accept_new_baseline`. Then copy `latest.json` to `baseline.json` in the same PR and say so in the commit message.
   `accept-new-baseline` only turns `NOT_COMPARABLE` into `BASELINE_ACCEPTED`; it never hides a regression.
5. **Pinned corpus:** the `eval` profile sets `briefwise.research.ingest.as-of` to the filing snapshot date. Leave it
   alone for a case change; bump it only together with a snapshot refresh (`data/filings/`), which re-baselines
   anyway.

## Another eval

Same shape: golden data outside the prompt pool, labelled first, encrypted if the source text is licensed, metrics
only in `evals/results/<eval>/`, a baseline file and a relative gate. Ask before adding a new dataset format.
