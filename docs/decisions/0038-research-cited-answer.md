# 0038. Research cited answer: Haiku 5.5, filings + news + daily move, claim-level validation, stored for audit

- Status: Accepted
- Date: 2026-11-30

## Context

M2 slice 7 adds the answer step of [DESIGN 7.3](../DESIGN.md#73-qa-with-citations-m2). The RM asks "why is X down?".
The answer is built only from supplied sources, every claim carries a citation, and when the sources do not support
an answer the reply is "I don't know". Retrieval is the slice 6 pipeline: deterministic rewriting, then vector
search ([ADR 0037](0037-deterministic-query-rewriting.md), filtered recall@5 0.632).

Four decision points (PLANNING M2 slice 7) must be settled before code:
- A1: answer model;
- A2: which sources the prompt gets;
- A3: output shape and hallucination control;
- A4: compliance, audit and the budget gate.

Constraints:
- Budget of 5 CHF/month or less ([DESIGN 13](../DESIGN.md#13-cost-control)).
- At most 5 passages ([DESIGN 12](../DESIGN.md#12-non-functional-requirements)).
- Compliance rules for texts ([DESIGN 11](../DESIGN.md#11-security-and-compliance)).
- Number grounding is checked by code, not by an LLM ([DESIGN 10](../DESIGN.md#10-evaluation-strategy)).
- The 2026-11-07 Domain Questions Log item: the budget gate runs before the replay advisor.

## Options

**A1: answer model.** Cost per answer assumes about 4k input tokens and 1k output tokens including thinking.
Prices are from the Anthropic price list cached 2026-11-03.
1. Haiku 5.5 ($0.10 / $0.50 per MTok), effort `low`: about 0.001 USD per answer. It is the same model as
   classification and the summary, so one pricing path. Synthesis across several passages may be weaker, which
   shows up as dropped claims, not as false ones, because the validator catches those.
2. Haiku 5.5, effort `medium` (its default): about 2x the output tokens. It may drop fewer claims; this is not
   measured.
3. Sonnet 5.5 ($2 / $10), effort `low`: about 0.018 USD per answer, roughly 18x more. Better wording and synthesis.
   DESIGN 13.4 reserves Sonnet for briefs.

Neither model takes `temperature`; `effort` is the setting instead ([ADR 0012](0012-news-classification-llm-call.md)).

**A2: sources.**
1. Up to 5 filing passages, plus up to 3 classified news items for the ticker from the last 7 days, plus the daily
   move (`MARKET_DATA`). Each source has its own citable id.
2. A hard cap of 5 sources in total, mixed. The prompt is smaller, but news can crowd out filing evidence.
3. Filings only. Simplest, but "why is X down?" then has no price fact and no recent news.

**A3: validation and confidence.** The answer comes back as `claims[]`, each with source ids and a short verbatim
quote. A deterministic validator drops claims that fail. Confidence options:
1. Derived in code from the share of claims kept and the top retrieval similarity.
2. Self-reported by the model. Cheap, but not calibrated.
3. Stricter variant: any failing claim turns the whole answer into "I don't know". Safer, with more refusals.

**A4: compliance, audit and budget.**
1. Run `checkText` on the answer and refuse on a violation. Refuse forecast questions in code before any LLM call.
   Store every Q&A. No client disclaimer, because the text is internal to the RM. Check the budget only for live
   calls.
2. Same, plus the fixed disclaimer on every answer.
3. Same, but the budget stays checked before replay, as in the news adapters.

## Decision

**A1: Haiku 5.5, effort `low`.**
- Feature `research-answer`, explicit `maxTokens` 2048.
- Daily budget 0.05 USD, about 50 answers.
- The model name lives only in `application.yml`.
- Revisit with the slice 9 answer eval if too many claims are dropped.
- Few-shot: two synthetic examples in `system.md`, about a fictional company and never from `rag_golden.json`:
  - an answered case, with exact quotes;
  - a case where the sources do not answer, with empty claims.

  They teach the two behaviours the validator enforces, verbatim quotes and "I don't know". `ResearchAnswerPromptTest`
  runs the answered example through the validator. Instructions only (no examples) was the alternative; a
  paraphrased quote is a dropped claim.
- Caching: the global `SYSTEM_ONLY` strategy stays, with no per-feature override. Questions are sporadic, so most
  calls pay the cache-write premium (under 0.0001 USD per call), and bursts read from the cache.
- Structure vs content: only structurally invalid output is re-asked (no claims list, a null claim, more than 6
  claims). A claim that fails validation is dropped, never re-asked.

**A2: up to 5 filing passages + up to 3 news items + the daily move.**
- Filing passages come from the slice 6 search: rewritten, vector, top 5.
- News: up to 3 classified items for the ticker from the last 7 days, through a new per-ticker `NewsFacade` method.
- The daily move comes from `MarketFacade.getDailyMove`, with `SourceType.MARKET_DATA`.
- Every source gets its own id: `M1`, `N1..N3`, `F1..F5`.
- Untrusted text (news, filings) is screened before the call and placed in delimited `<passage id=...>` blocks.
- Prompt order: stable system rules first, then the move, news and filings, then the question last.

**A3: claim-level validation with derived confidence.**
- Output: `claims[]`, each with `sourceIds[]` and a short verbatim `quote`.
- `AnswerValidator` (pure domain) drops a claim when:
  - a cited id was not supplied;
  - the normalised quote is not found in a cited source (case, whitespace and quote marks normalised);
  - a number in the claim does not appear in its cited sources.
- No claims left -> "I don't know".
- Invalid structure -> one re-ask, then a fallback with a flag ("I don't know", `isFallback`).
- Confidence is computed by code, never reported by the model:
  - `HIGH` when at least 80% of claims are kept and the top similarity is high;
  - `LOW` when under 50% are kept or the top similarity is weak;
  - `MEDIUM` otherwise.
  - The similarity thresholds are config values, set from the eval's answerable vs unanswerable top-1 similarities.

**A4: checked, stored, no client disclaimer, budget only for live calls.**
- `ComplianceFacade.checkText` runs on the validated answer. A violation (recommendation, forecast) gives a refusal.
- Forecast questions ("will it recover?", "should I sell?") are refused by a code gate before any LLM call.
- Every Q&A is stored in `research_answers` (Flyway V21) for audit and reload: question, sources, claims, dropped
  claims, confidence, generation id.
- No client disclaimer, because the text is internal to the RM. The answer carries an "AI-generated, internal" marker.
- Budget gate: checked only for live calls; a replay hit skips it. This closes the 2026-11-07 Domain Questions Log
  item for this adapter. The news adapters keep their order until they are touched.

## Consequences

- Positive:
  - The cost of an answer is negligible (about 0.001 USD).
  - Made-up citations, quotes and numbers cannot reach the RM: they are dropped by code, not judged by a model.
  - Every answer can be audited and reloaded.
  - Confidence is reproducible.
- Negative:
  - Haiku may write fewer usable claims than Sonnet, which shows up as more "I don't know" answers.
  - Verbatim quotes add output tokens.
  - Exact quote matching rejects claims whose quote was reworded.
  - `NewsFacade` gains a method.
  - The budget check now differs between adapters until the news adapters follow.
- Follow-ups:
  - The slice 9 answer eval measures citation correctness, "I don't know" accuracy and the share of claims dropped.
  - Revisit A1 (Sonnet or effort `medium`) and RR1 (reranking) with those numbers.
  - Apply the live-only budget check to the news adapters when they are next changed.

## Update 2026-12-01: as built

- Confidence thresholds (yours): `high-similarity` 0.781 (the unanswerable maximum of the 2026-11-29 retrieval eval)
  and `low-similarity` 0.684 (the answerable minimum). The two distributions overlap, so most answers are `MEDIUM`.
- `ask(question, ticker?)` (yours): news and the daily move are added only when exactly one company is known, either
  the RM's ticker or the one the query rewriter found. Otherwise the answer uses filings only.
- Compliance on the answer (yours): the kept claims are the passages (cited ids as citations), the disclaimer rule
  is skipped, and any other violation refuses the whole answer.
- The RM waits for the answer, so the adapter does not defer:
  - a used-up budget throws `UsageLimitExceededException` (HTTP 429);
  - a replay miss throws `ReplayMissException` (HTTP 422);
  - no chat model throws `FeatureUnavailableException` (HTTP 503, new in `shared`).

  None of these stores an answer.
- The daily move sentence prints amounts with at least two decimals and no padding zeros (closes are stored as
  `NUMERIC(18, 6)`), so the model can quote it and the RM can read it.
