# 0040. Research answer eval: code metrics plus a calibrated Sonnet judge, fixed floors, Batch API

- Status: Accepted
- Date: 2026-12-12

## Context

M2 slice 9 measures the cited research answer ([ADR 0038](0038-research-cited-answer.md)) end to end on the RAG
golden set ([ADR 0034](0034-rag-golden-set.md)). The golden set has 45 filing questions:
- 32 answerable;
- 6 multi-ticker;
- 7 unanswerable.

Retrieval is already gated ([ADR 0035](0035-retrieval-metrics-and-gate.md)). This eval covers the answer step.
[DESIGN 10](../DESIGN.md#10-evaluation-strategy) asks for faithfulness and citation correctness, a judge calibrated on
30–50 human-scored examples, and acceptance criteria fixed before the numbers are seen.

Decision point RE3 (PLANNING M2 slice 9) has these parts: metrics, judge, judge model, gate, how calls are made,
and the demo recordings the slice also planned.

What code already guarantees for every kept claim (`AnswerValidator`):
- it cites a supplied source;
- its quote appears verbatim in that source;
- every number in it appears in the sources.

What code cannot check: whether the claim's *meaning* follows from its quote. Examples are a wrong direction ("rose"
for a decline), an overreach ("because of X" when the quote only lists X), or a claim built from two unrelated
sentences.

The eval database holds only the filing snapshot. It has no prices and no news, so eval answers are built from filing
passages only.

## Options

**Faithfulness**
1. **Code metrics only.** Answer status per case kind, claim keep rate, drop reasons, whether the anchor passage is
   cited. Reproducible and free. Blind to the meaning failures above.
2. **Code metrics plus an LLM judge per kept claim.** The judge sees `(question, claim, quote, cited passage)` and
   returns `SUPPORTED`, `PARTIAL` or `UNSUPPORTED` with a one-line reason. It covers meaning. But it is a second
   model that can be wrong, so it must be calibrated against human labels.
3. **A local NLI (entailment) model.** Free per run. It adds a Python or ONNX dependency and has no financial
   calibration.

**Judge model** (about 180 kept claims per run, about 600 input tokens each)
1. **Sonnet 5.5.** A different and stronger model than the Haiku 5.5 answerer, so less *self-preference bias* (a
   model tends to rate output like its own as correct). About 0.2 USD per run at batch price.
2. **Haiku 5.5.** About 0.01 USD per run. The same model judges its own output, so scores may be lenient.

**Gate** (LLM output varies between runs, so an exact baseline match is impossible)
1. **Floors fixed now, plus a baseline drop.** Absolute acceptance criteria set before the first run, and at most a
   5 pp drop against `baseline.json` on the rates with enough cases.
2. **Baseline drop only.** The first baseline is accepted whatever it is.
3. **Report only.** No gate until a few runs show the variance.

**Calls**
1. **Message Batches API** (as in [ADR 0018](0018-classification-eval.md)): half price. Results come within minutes
   to an hour. Request shape identical to production.
2. **Synchronous calls** through `LlmResearchAnswerer`: reuses the code exactly, faster, full price.

**Batch code.** The submit, poll, cancel and collect logic is in `news.infrastructure.ai.AnthropicBatchClassifier`,
and research may not import it.
1. Extract it to `shared.infrastructure.ai`.
2. Copy it into research.

**Demo recordings.** Eval prompts hold filing passages only. In the demo, a single-company question also gets the
daily move and the news of the last 7 days, and that window moves with the clock. Eval recordings would therefore miss
in the demo.
1. Record demo answers separately: a fixed set of demo questions, demo data, a pinned clock.
2. Load the demo prices and news into the eval database and pin the clock in both profiles. This couples the eval
   results to the demo data.

## Decision

- **Faithfulness: option 2.** Code metrics plus a Sonnet 5.5 judge per kept claim.
- **Metrics:**

  | Metric | Definition | Use |
  |---|---|---|
  | "I don't know" accuracy | share of `UNANSWERABLE` cases that abstain: `NO_ANSWER`, or refused by the question gate (forecast or advice question, no model call); a compliance refusal of a drafted answer does not count | floor |
  | answered rate, anchor retrieved | share of answerable and multi-ticker cases whose anchor is in the top 5 that end `ANSWERED` (separates the answer step from retrieval misses) | floor + baseline |
  | judge `SUPPORTED` share | of all kept claims | floor + baseline |
  | judge `UNSUPPORTED` share | of all kept claims | floor |
  | compliance refusals | answers refused by the answer compliance check | floor |
  | answered rate, all | answerable and multi-ticker cases ending `ANSWERED` | report |
  | claim keep rate, drop reasons | from `AnswerValidator` | report |
  | anchor-cited rate | answered cases where a kept claim cites a passage that contains an anchor | report |
  | cost, tokens | answers and judge, at batch price | report |

- **Floors**, fixed before the first run. The gate fails if any floor is missed:
  - "I don't know" accuracy >= 6/7 (0.85);
  - answered rate with the anchor retrieved >= 0.80;
  - judge `SUPPORTED` >= 0.90;
  - judge `UNSUPPORTED` <= 0.05;
  - compliance refusals == 0.
- **Baseline drop:** at most 5 pp below `evals/results/research-answer/baseline.json` on the answered rate with the
  anchor retrieved and on the `SUPPORTED` share.
  - **Comparable** (as in [ADR 0022](0022-eval-baseline-comparability.md)) only on the same golden set, the same
    judge (model and prompt version: the ruler) and the same corpus (filing `as-of`, chunker version, embedding
    model). Otherwise the run is `NOT_COMPARABLE` and fails, unless a new baseline is accepted on purpose.
  - **Measured, not a reason to refuse:** a different answer model, answer prompt version or search method. These
    are what the gate exists to catch, and the report names them.
  - Seven unanswerable cases are too few for a percentage-point drop, so that metric has only its floor.
- **Judge:**
  - **Model:** Sonnet 5.5 (`briefwise.research.eval.answer.batch.judge-model`, priced in `application.yml`),
    effort `low`, 512 max tokens.
  - **Prompt:** `prompts/research-judge/` (versioned, synthetic few-shot). It has native structured output:
    `verdict` plus `reason`.
  - **Untrusted content:** the cited passage was screened at ingest. It goes in a data block after the
    instructions.
- **Judge calibration:**
  - **Export:** every run writes a blind labelling sheet of the kept claims (`latest-claims.csv`, judge verdicts
    left out) and the judge's verdicts on the same keys (`latest-judge.csv`) to `evals/results/research-answer/`.
    The labelled sheet is committed as `calibration/labels.csv`, the verdicts as `calibration/judge.csv`; the run
    joins them on the claim key.
  - **Your labels:** you label 30–50 claims with the same three verdicts.
  - **Agreement:** a test computes it: percent agreement, plus Cohen's kappa (agreement corrected for chance).
  - **Threshold:** kappa >= 0.6 ("substantial") before the judge floors gate CI. Until then the judge floors
    are reported but not gated.
  - **Result (2026-12-13, judge prompt v1, first live run):** you labelled all 96 kept claims. Agreement 91/96
    (0.948), chance agreement 0.820, **kappa 0.710**: calibrated, so the judge floors gate from the next run. All 5
    disagreements are judge `PARTIAL` against your `SUPPORTED` (`msft-04#5`, `jnj-01#3`, `jnj-03#0`, `ko-02#1`,
    `multi-03#1`): the judge is stricter than you, never more lenient. You kept the judge as it is (your call): a
    strict faithfulness judge is the safe side, so its SUPPORTED 0.875 (your labels: 0.927) is treated as a real
    gap below the 0.90 floor, to close in the answer prompt, not in the floor or the judge.
  - **Answer prompt follow-up (2026-12-13, your choice of option "answer prompt v2" over "judge v2 + answer v2"):**
    about half the PARTIAL claims named a filing type or date that only the source attribute carries (the judge sees
    passage text only); the rest widened a scope, relabelled a period, dropped a qualifier or read a table row as a
    cause. Runs on the same throwaway corpus, judge v1 gated:

    | Answer prompt | SUPPORTED | UNSUPPORTED | Answered, anchor retrieved | Verdict | Cost USD |
    |---|---|---|---|---|---|
    | v1 (old baseline) | 0.875 (84/96) | 0 | 25/25 | NO_BASELINE | 0.147 |
    | v2: claims say only what the passage text says (no form type or date from the attribute, the passage's own period, scope and qualifiers, no unstated causes) | 0.903 (84/93) | 0.011 | 23/25 | REGRESSED | 0.138 |
    | v3: v2 + answer a question that names the period in other words ("last spring") | **0.934 (85/91)** | 0.011 | 24/25 | PASSED | 0.138 |

    v2 lost `nvda-02` ("last spring") and `xom-03` ("second quarter"): the period rule made the model abstain when the
    question's period wording differed from the passage. v3 is adopted and is the new `baseline.json`; `xom-03`
    still abstains (anchor retrieved).
- **Calls: option 1, Batch API.**
  - **Flow:** answers are one batch with the production prompt, schema, model, `maxTokens` and effort, and no
    re-ask: the eval measures the first attempt. The kept claims of all answers then go to the judge as a second
    batch.
  - **Budget:** feature `research-answer-eval`, 1.00 USD per day. Before each batch, a worst-case estimate (nothing
    cached, every request at max tokens) must fit the remaining budget. Set during the implementation: the judge's
    worst case is about 0.8 USD (about 250 claims of ~2.5k input tokens at max 512 output on Sonnet 5.5, batch
    price), more than 0.50, although a real run costs about 0.25.
  - **Search filter:** a case's search is filtered to its ticker when the case names exactly one company (as the
    UI's ticker field would); multi-ticker and company-less cases search unfiltered, so the rewrite decides.
  - **Recording:** each answer is recorded with the production replay key, so a local re-run can replay it.
- **Batch code: option 1.**
  - **Shared runner:** `shared.infrastructure.ai.AnthropicBatchRunner` does submit, poll, cancel, stream the
    results, extract the text and the usage.
  - **Shared client:** one SDK client bean, with `briefwise.llm.batch.poll-interval` and `request-timeout`.
  - **Per eval:** each eval keeps its own feature, `max-wait` and `cancel-wait`, its requests and its parsing.
- **Demo recordings: option 1.** Moved to M6 (demo profile). Slice 9 no longer promises demo replay of answers.
- **Slice split:** 9a is offline and can be tested with WireMock (this decision, code, job, workflow). 9b is the first
  live run, your calibration labels, the baseline, the README section and the `rag-retrieval` skill.
- **Workflow:** `rag-answer-eval.yml`, separate from `rag-eval.yml`: that one is free, runs on research code changes
  and cancels a superseded run, while a submitted batch is paid for and must not be cancelled.

## Consequences

- A meaning error in a claim can now be caught, but only as well as the judge is calibrated. Until kappa >= 0.6 the
  judge numbers are reported, not gated.
- Run cost is about 0.25 USD (about 0.02 for answers and about 0.2 for the judge, at batch price), inside the budget
  of 5 CHF per month at a few runs per month. The paid job runs only on `workflow_dispatch` or changes under
  `prompts/research-*/**` and `evals/rag_golden.json`.
- Answers come from filings only (the eval database has no prices or news), so the daily move and news parts of
  the prompt are not evaluated. Revisit when the golden set gets move or news cases.
- The floors are a starting point that you set as the stand-in domain expert. Change them only through a new ADR,
  never after seeing a run.
- Refactoring the news batch adapter is covered by `AnthropicBatchClassifierIT`.
