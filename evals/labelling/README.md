# Hand labelling: news headlines

Input for the classification golden set (M1 slice 8) and the few-shot pool (slice 4). Label **before** any model
output exists for these items, so the model's answers cannot shape the labels.

## Export

1. Start the stack: `docker compose up -d postgres` (repo root).
2. Run one ingest with a long lookback (needs a free Finnhub key; the free tier has one year of history):

   ```powershell
   $env:FINNHUB_API_KEY = "<your key>"
   cd app
   ./mvnw spring-boot:run "-Dspring-boot.run.arguments=--briefwise.news.ingest.lookback-days=30 --briefwise.news.kafka.consumer-enabled=false"
   ```

   Then, in a second terminal, run the ingest job once (the consumer is off, so nothing is classified; without Kafka
   the `publish` step reports `FAILED`, which is fine here):

   ```powershell
   Invoke-RestMethod -Method Post http://localhost:8080/api/admin/jobs/news-ingest/run | ConvertTo-Json -Depth 5
   ```

   Check `inserted` in the `ingest` step, then stop the app.
3. Export (repo root):

   ```powershell
   [Console]::OutputEncoding = [Text.Encoding]::UTF8   # else PowerShell 5.1 garbles curly quotes (2026-10-23 export)
   Get-Content evals/labelling/export_headlines.sql | docker compose exec -T postgres psql -U briefwise -d briefwise --csv -q -f - | Select-Object -Skip 2 | Set-Content -Encoding utf8 evals/labelling/headlines_to_label.csv
   ```

   (`-Skip 2` drops the `setseed` result and an empty line; the first line must be the CSV header `split,id,...`.)
4. Append the stratified company sample. The random export is mostly passing mentions (Finnhub tags tickers
   loosely), so it has almost no HIGH-relevance or non-`OTHER` items. Headlines that name the held company fill
   those classes; already-labelled rows are skipped and never re-split:

   ```powershell
   Get-Content evals/labelling/export_company_headlines.sql | docker compose exec -T postgres psql -U briefwise -d briefwise --csv -q -f - | Select-Object -Skip 2 | Set-Content -Encoding utf8 evals/labelling/company_candidates.csv
   python evals/labelling/append_company_sample.py evals/labelling/company_candidates.csv evals/labelling/headlines_to_label.csv 16
   ```

   The `sample` column says where a row came from: `random` rows show the real distribution, `company` rows are
   oversampled. Report eval metrics per class and for `random` rows alone, never pretend the mix is representative.

## Rules

- Fill `sentiment`, `relevance`, `event_type`; mark `duplicate_of_id` when two rows report the same event (this
  checks the D1 threshold, [ADR 0009](../../docs/decisions/0009-news-dedup-and-etf-news.md)).
- `golden` rows are for the eval only, `fewshot` rows only for prompt examples. Never move a row between them.
- **Licence:** these are Finnhub headlines (personal use, no redistribution). The CSV files here are git-ignored;
  the golden set is committed only encrypted ([ADR 0018](../../docs/decisions/0018-classification-eval.md)).

## Golden set for the eval

Build `evals/sentiment_golden.csv` (golden rows, eval columns, mojibake repaired, few-shot leakage check), then
encrypt it for CI (repo root, Git Bash; `EVAL_DATA_PASSPHRASE` = the GitHub Secret):

```bash
python evals/labelling/build_golden.py evals/labelling/headlines_to_label.csv prompts/news-classification/system.md evals/sentiment_golden.csv
bash evals/scripts/encrypt-golden.sh   # writes evals/sentiment_golden.csv.gpg, the only committed copy
```

`evals/scripts/decrypt-golden.sh` restores the clear CSV (used by `evals.yml`).

## Label definitions

Agreed 2026-10-23 for labelling; the classification prompt (M1 slice 4) must use the same definitions.

| Column | Values | Meaning |
|---|---|---|
| `sentiment` | `NEGATIVE`, `NEUTRAL`, `POSITIVE` | Likely effect on the ticker's price from a shareholder's view, not the article's tone |
| `relevance` | `LOW`, `MEDIUM`, `HIGH` | Relative to the single ticker: would an RM whose client holds it want to see it this morning? `HIGH` = company-specific and likely price-moving (earnings, downgrade, lawsuit, deal); `MEDIUM` = company-specific but minor; `LOW` = clickbait, generic market talk, passing mention |
| `event_type` | `EARNINGS`, `GUIDANCE`, `M_AND_A`, `REGULATORY`, `LITIGATION`, `MANAGEMENT`, `MACRO`, `PRODUCT`, `ANALYST`, `OTHER` | Main event; `ANALYST` = sell-side rating or price-target changes and reiterations (added 2026-10-24, [ADR 0014](../../docs/decisions/0014-classification-output-shape.md)); contributor opinion pieces stay `OTHER`; customer contracts and partnerships are `PRODUCT` |
| `duplicate_of_id` | an earlier row's `id` | Same event as that row; empty otherwise |
| `notes` | free text | Doubts, the chosen ticker for multi-ticker rows |

- **Multi-ticker rows:** one label, from the view of the most affected ticker; name that ticker in `notes`.
- Label from headline + summary only (what the model sees); do not open the link.

## Provenance of the current labels

The 2026-10-23 exports (200 `random` + 144 `company` rows) were labelled by Claude (Opus 5.5) as a draft, using the definitions above, before
any classification prompt existed. Because the classifier under evaluation is also an LLM, these labels may share
its biases: eval scores against them measure agreement with Claude, not ground truth. Before slice 8 treats them as
the golden set, a human reviews them (at least a random sample of golden rows) and records the agreement rate here.

- 2026-10-23: maintainer spot-checked about 40 rows; no disagreements (agreement ~100% on that sample).
- 2026-10-24: 22 rows relabelled `OTHER` -> `ANALYST` (notes named a sell-side downgrade, upgrade, target change or
  reiteration; 14 golden, 8 few-shot). Left `OTHER`: 4 contributor ratings, 1 opinion on an analyst call, 1
  partnership with a target raise, 1 target vs export-ban mix.
- 2026-10-28: maintainer reviewed the 14 golden `ANALYST` rows and accepted all 14 (agreement 14/14). Borderline
  rows kept as labelled: an analyst-forecast roundup led by Meta tagged JPM (`POSITIVE`/`LOW`), a contributor "sell"
  piece on NVDA (`ANALYST`, not `OTHER`), target raises after Q3 results (`ANALYST`, not `EARNINGS`).
- 2026-10-28: 3 summaries repaired by `build_golden.py` (UTF-8 read as Latin-1 in the export: `’`, `—`); labels
  unchanged.

# RAG golden set: filing questions

`evals/rag_golden.json` holds the retrieval and answer cases for M2 ([ADR 0034](../../docs/decisions/0034-rag-golden-set.md)).
Filings are public, so the set is committed in plain text. There is no export step: cases are written against the
committed filing snapshot `data/filings/`.

## Format

- `formatVersion` (1), `cases[]`.
- Each case has `id`, `question`, `kind`, `tickers[]`, `anchors[]` and `note`.
  - `kind` is `ANSWERABLE`, `MULTI_TICKER` or `UNANSWERABLE`.
  - Each anchor is `{accessionNo, itemId, span}`.

## Rules

`RagGoldenSetTest` checks these rules on every build:
- A span is copied verbatim from its section. It is compared after NFC and whitespace collapsing, case kept, and is
  8–40 words long so it fits in one 512-token chunk.
- A question is phrased the way an RM would ask it. It never contains a run of 4 or more words from its span
  (compared lower-case, letters and digits only).
- Anchors per kind:
  - Anchors of the same company are alternatives: any one of them answers the question for that company. Each company
    has 1–3 anchors, and every ticker of a case has at least one.
  - `ANSWERABLE` cases have one ticker.
  - `MULTI_TICKER` cases have 2 or more tickers, each covered.
  - `UNANSWERABLE` cases have no anchors. These are forecasts, recommendation requests, facts not in the corpus, and
    companies not in the corpus.
- An anchor's ticker is in the case's `tickers`.
- Cases are written before any retrieval output exists, and a case is never edited after looking at search results.
  - A case that turns out wrong (for example a missing second anchor) is fixed with a note here.
  - Fixing a case changes the golden SHA-256, so the next eval run is `NOT_COMPARABLE` and needs a new baseline
    (ADR 0035).

## Provenance

- 2026-11-28: 45 cases (32 answerable, 6 multi-ticker, 7 unanswerable) drafted by Claude (Opus 5.5).
  - Source: the snapshot text of the 9 held companies (`html-2/sections-2`), read with keyword searches. No search
    code existed yet.
  - Unanswerable facts were checked as absent by text search (Brazil market share, Swiss headcount, MSCI rating).
  - Labels written by an LLM can share an LLM retriever's or answerer's biases ([DESIGN 10](../../docs/DESIGN.md#10-evaluation-strategy)).
    A human review of a sample is required before the baseline is relied on.
- 2026-11-28: maintainer reviewed 15 cases (aapl-01, amzn-02, msft-03, msft-04, nvda-01, nvda-04, jpm-02, jpm-04,
  jnj-03, ko-01, pg-02, xom-02, multi-02, multi-06, none-05) and accepted all 15 (agreement 15/15).
- 2026-11-28, pooling after the first vector run ([ADR 0034](../../docs/decisions/0034-rag-golden-set.md) update):
  - **Pool:** the top 5 of the 23 filtered misses, 114 passages.
  - **Proposals:** Claude proposed 12 passages that answer as well as the original anchor. These are mostly the same
    figure in another filing (earnings release vs 10-Q, another period of the same measure).
  - **Judgment:** the maintainer accepted all 12, now extra anchors in 10 cases (jnj-01 x2, ko-02, nvda-02 x2,
    msft-03, amzn-03, multi-03, multi-04, jnj-03, xom-03, multi-06). 62 anchors in total.
  - **Pooling bias:** only retrieved passages were judged. Repeat the pooling with the slice 5 hybrid results.
