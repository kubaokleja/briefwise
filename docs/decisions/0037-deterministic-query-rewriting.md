# 0037. Query rewriting is deterministic (company aliases, period -> filing-date window); reranking deferred

- Status: Accepted
- Date: 2026-11-29

## Context

[DESIGN 7.3](../DESIGN.md#73-qa-with-citations-m2) puts query rewriting (ticker, period, event type) and reranking
between the RM's question and the answer. Slice 5 left vector search as the default with filtered recall@5 0.579
([ADR 0036](0036-hybrid-retrieval.md)). Most of the 17 filtered misses ask about a **period**: "in November",
"first quarter", "Q3", "last quarter". In those misses the top hits are chunk #0 of the same company's press
release from **another quarter**. The ticker filter adds nothing measurable (filtered = unfiltered = 0.579).

When the golden anchors are mapped to filing dates (2026-11-29), two shapes appear:
- A **reported period** ("JPMorgan's third quarter") sits in filings made *after* the period ends: the 8-K earnings
  release about 2 weeks later, the 10-Q within 40 days and the 10-K within 60.
- An **event** ("did Apple raise debt in November?") sits in an 8-K filed *in* that month, within 4 business days.

Fiscal calendars differ. Apple's year ends in September, Microsoft's and P&G's in June, Nvidia's in January, so
"Apple's third quarter" is April to June.

## Options

**Q1, query rewriting**
1. **Deterministic `QueryRewriter`** (pure domain): company aliases -> tickers, period phrases -> a filing-date
   window.
   - Free, instant and deterministic, so the eval stays cost 0 and replayable.
   - Covers only the phrases it knows and never rephrases a question.
   - Its vocabulary was written while looking at the golden set: a bias (see Consequences).
2. **LLM structured output** (`RewrittenQuery`: tickers, period, event types, search phrases).
   - Handles any wording and can rephrase towards filing language.
   - One call per question (cost, about a second of latency, the budget gate).
   - The eval would need replay fixtures for the rewrites **and** recorded query embeddings for every rewritten
     phrase.
3. **Both**: rules first, the LLM when the rules find nothing. Most moving parts.

**Sub-decisions of option 1**
- *Fiscal year-end*:
  - (a) the month of `period_of_report` on the ticker's latest stored 10-K, a day <= 7 counting as the previous month
    (52/53-week years);
  - (b) a config map;
  - (c) calendar quarters only.
- *Company names*:
  - (a) a config alias map per ticker;
  - (b) derived from instrument names plus extras;
  - (c) none.
- *Window*:
  - (a) two kinds, reporting window and event window;
  - (b) one wide window [start, end + 75 days], which includes the previous quarter's report, the document confused
    today.
- *Eval "as of" date*:
  - (a) eval config;
  - (b) a field in `rag_golden.json`, which changes its fingerprint and forces a new baseline.

**RR1, reranking**
1. **None for now.**
2. **LLM reranker** (top 20 -> top 5): about 10k input tokens per question, plus a paid recording run for the eval.
3. **Cross-encoder** (e.g. bge-reranker via ONNX / DJL, or Ollama): free per call, but a heavy new dependency and
   a model in CI or replay fixtures.

## Decision

**Q1: option 1, deterministic.** Sub-decisions: (a) fiscal year-end from the latest stored 10-K, (a) config alias
map, (a) two window kinds, (a) eval as-of in config.

- **Tickers.** `briefwise.research.rewrite.aliases` maps each ticker to its names ("Apple"; "Johnson & Johnson",
  "J&J"). Names match as whole words, case-insensitively. A ticker symbol of 3+ letters also matches, case-sensitively
  ("AAPL"). Bare short symbols are words ("V", "KO", "CAT") and never match.
- **Periods.** Two kinds of filing-date window, all dates inclusive:
  - *Reporting window* (period end + 1 day .. period end + 75 days), for a completed quarter or fiscal year: "Q3",
    "third quarter", "second-quarter", "the December quarter", "last / latest / previous quarter", "last fiscal
    year", "fiscal 2026", "FY2026". The most recent completed occurrence is taken unless a year is named.
  - *Event window* (period start .. period end + 7 days, capped at as-of), for a month or season ("in November",
    "this summer", "last spring") and for the current period ("this quarter", "this year", "this fiscal year",
    "year to date").
- **Not rewritten.**
  - Vague words ("recent", "lately", "now").
  - Future periods ("next month", "in 2027").
  - A bare year, and "start of the year".
  - A question whose phrases resolve to different windows.
- **Fiscal calendars.**
  - Quarters, fiscal years and "this / last quarter" use the common fiscal calendar of the question's tickers. No
    ticker means calendar quarters.
  - Tickers that disagree, or a ticker without a stored 10-K, leave those phrases unfiltered.
  - Calendar-named phrases (months, seasons, "the December quarter") need no calendar.
- **Filters the caller set win.** The rewrite fills tickers only when the caller gave none, and a period only when
  the caller gave no date.
- **If narrowing finds nothing, the original query runs.** For example, a quarter that has ended but is not reported
  yet.
- **As-of.** Users get today (`Clock`). The eval gets `briefwise.research.eval.as-of` = 2026-11-29, the day the golden
  set was written. The golden fingerprint is unchanged.
- **Wiring.** The rewrite lives in `ChunkRetriever`, so search and eval share it. It is switched by
  `briefwise.research.rewrite.enabled`. The eval runs every search method with the rewrite off and on, and gates the
  configured pair.

**RR1: none for now.** A reranker can only reorder what the search returns, so it pays off only if the misses
have their anchors at ranks 6 to 20. That is checked on the rewriting result (Result below).

## Result

**Run.** Retrieval eval of 2026-11-29 ([ADR 0035](0035-retrieval-metrics-and-gate.md)) on a throwaway DB loaded
from the snapshots (110 filings, 2,295 chunks). Query vectors were replayed and as-of was 2026-11-29. Cost 0.
Filtered numbers, 38 answerable cases:

| Method | Rewrite off: recall@5 / MRR@10 | Rewrite on: recall@5 / MRR@10 |
|---|---|---|
| Vector | 0.579 / 0.395 | **0.632 / 0.472** |
| Keyword | 0.184 / 0.121 | 0.316 / 0.206 |
| Hybrid | 0.329 / 0.209 | 0.487 / 0.302 |

**Vector, case by case:**
- Fixed (recall 0 -> 1): `aapl-03` ("in November") and `jpm-02` ("Q3").
- Anchor moved to rank 1: `aapl-04` ("the December quarter"), `msft-01` ("latest quarter") and `pg-03` ("this
  quarter").
- Moved up: `nvda-02`, from rank 3 to 2.
- Near misses, now in ranks 6 to 8: `aapl-01` and `jpm-03`.
- Still missed despite the right window: `amzn-01` and `pg-01`.
- No case got worse.
- `none-03` (Tesla, no filings) found nothing after narrowing and fell back to the original query.
- XOM has no stored 10-K, so "second quarter" is not rewritten for Exxon (the "unknown calendar" rule). Both XOM
  cases were hits already.

**Outcome (your call, 2026-11-29).**
- Rewriting is adopted: `briefwise.research.rewrite.enabled: true`.
- The new baseline is `VECTOR+REWRITE`, filtered recall@5 0.632.
- Vector stays the method: rewriting lifts keyword and hybrid more, but they stay below vector.
- RR1 stays deferred. Only two misses sit in ranks 6 to 10, too few to pay for a reranker today.

**Seen on the way, not gated.**
- With rewriting off, keyword and hybrid moved between two fresh loads (hybrid 0.303 -> 0.329) with no code change.
- Cause: chunk ids are random per load, and ties in `ts_rank_cd` and RRF break by chunk id.
- Logged in the Domain Questions Log.

## Consequences

- Rewriting costs nothing and adds about one SQL lookup per ticker (fiscal year-end).
- **Bias.** The phrase list was written with the golden questions in view, so the measured gain is an upper bound.
  Follow-up: new held-out golden cases with other period wordings (`new-eval-case`), measured before any phrase is
  added.
- A missed phrase only costs the gain, never a result: no window means no filter, and an empty narrowed search
  falls back.
- Fiscal year-end needs a stored 10-K. A company with only 8-Ks gets no fiscal-relative filter.
- Revisit:
  - Q1 option 2 or 3 (LLM rewriting) when RMs' real wording escapes the rules, or when slice 7 needs event types.
  - RR1 when the answer eval (slice 9) shows the right passage outside the top 5.
