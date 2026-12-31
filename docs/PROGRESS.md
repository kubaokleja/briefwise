# Progress log

Newest entry first. Copy the template below for each session (`session-wrap-up` skill does this).

## Template

```markdown
## Session N — YYYY-MM-DD — <short title>

**Phase:** M? / task
**Goal:** one sentence

**Done**
- ...

**Decisions** (link ADRs)
- ...

**AI concepts introduced / explained**
- ...

**Domain questions added** (also in PLANNING)
- ...

**Open questions / blockers**
- ...

**Next session**
- ...

**Proposed commit message**
> ...
```

---

## Session 36 — 2026-12-31 — Spring AI 2.1.1 upgrade

**Phase:** maintenance (Dependabot #47)
**Goal:** upgrade Spring AI without changing what we send or how we price it.

**Done**
- Spring AI 2.0.2 -> 2.1.1; request bodies to Claude are unchanged.
- The new Anthropic SDK uses API version 2026-10-21 and sends the key as `Authorization: Bearer` (documented, accepted).
- Prompt tokens now include cached tokens; `ChatTokenCounts` subtracts them so they are not billed twice.

**Decisions**
- No AI decision: model, prompts, effort, max tokens and caching are as before.

**Open questions / blockers**
- Checked against WireMock and the docs only; no live call has been made on 2.1.1.

## Session 35 — 2026-12-30 — M3 slice 8: risk screens, M3 wrap-up

**Phase:** M3 / slice 8
**Goal:** The RM sees the risk figures and alerts.

**Done**
- Portfolio: VaR against its limit, open alerts, per-position heatmap, forecast vs realised volatility chart
  (recharts 3.11.3, loaded on demand). Dashboard: alert count per portfolio.
- Skill `quant-model`; README and DESIGN as built.
- Looked at both screens on a temporary database with the committed prices and a real batch run.

**Open**
- CI has not run on the M3 PRs (runs stay queued on GitHub); merging is yours.
- The forecast line starts as a single point and fills in as daily batches run.
- Sentiment feature (F3) still to decide.

**AI concepts introduced / explained**
- None new: the screens show the model of [the volatility note](ai-notes/volatility-forecasting.md).

**Next session**
- AI experiments block.

---

## Session 34 — 2026-12-30 — M3 slice 7: risk API

**Phase:** M3 / slice 7
**Goal:** The UI can show forecasts, portfolio VaR and alerts, each with its source.

**Done**
- `GET /api/risk/forecasts`, `/instruments/{ticker}/volatility`, `/portfolios/{id}`, `/alerts`; OpenAPI, UI types,
  `docs/api.http`, `RiskControllerIT`.
- V25: alerts keep model name, version and `data_through`.

**AI concepts introduced / explained**
- None: no AI in this slice.

**Next session**
- Slice 8: risk UI and M3 wrap-up.

---

## Session 33 — 2026-12-30 — M3 slice 6: portfolio VaR and risk alerts

**Phase:** M3 / slice 6
**Goal:** Every portfolio has a VaR and the RM gets an alert when risk jumps.

**Done**
- `PortfolioVar`, three alert rules, V24 `risk_alerts`, `RiskFacade.evaluateAlerts` / `getAlerts` / `getPortfolioRisk`.
- Job `risk-alerts` and the third step of the morning pipeline.

**Decisions**
- [ADR 0048](decisions/0048-portfolio-var-and-alerts.md): EWMA covariance for portfolio VaR (95% only), alert rules
  and limits.

**What was measured, for a Relationship Manager**
1. We checked three ways of putting instrument risks together on your three portfolios over 750 past days.
2. Simply adding them up overstated risk: losses passed that figure on 0.3 to 3 days in 100 instead of 5.
3. The method chosen counts that holdings do not all fall together, and was passed on 4 to 5 days in 100.
4. It is too optimistic for rare large losses, so portfolios show the 95% figure only.
5. An alert means "look at this", not "act": it compares a figure with a fixed limit.

**AI concepts introduced / explained**
- None: no AI in this slice.

**Next session**
- Slice 7: risk API.

---

## Session 32 — 2026-12-30 — M3 slice 5: risk_forecasts and the quant batch

**Phase:** M3 / slice 5
**Goal:** Forecasts reach the database every morning and Java can read them.

**Done**
- V23: `risk_forecasts` and `quant_runs`. `risk` context: `RiskForecast`, JDBC repository, `getForecast` / `getForecasts`.
- `briefwise_quant.batch` (psycopg, one transaction, `--dry-run`); SQL files that `RiskFacadeIT` also runs.
- `morning-pipeline.yml` runs the batch after the price import; `quant-eval.yml` gates model changes.
- `./mvnw verify` green (749 unit, 227 integration, 1 JSON logging), 72 quant tests; end-to-end run on a throwaway
  Postgres: 36 forecasts, a second run updated them.

**Decisions**
- [ADR 0047](decisions/0047-python-writes-risk-forecasts.md). DESIGN 6.1 and 6.3 updated to match.

**AI concepts introduced / explained**
- None: no AI in this slice.

**Open questions / blockers**
- The batch and the new workflows have not run on GitHub Actions or against Neon.
- A restricted database role for the batch would be a Neon change: yours to decide.

**Next session**
- Slice 6: portfolio VaR and risk alerts.

---

## Session 31 — 2026-12-30 — M3 slices 2-4: volatility models and VaR

**Phase:** M3 / slices 2, 3, 4 (quant)
**Goal:** Forecast next-day volatility and VaR with a model that beats a simple baseline.

**Done**
- Walk-forward harness, EWMA baseline, GARCH(1,1), filtered historical VaR, Kupiec / Christoffersen, LightGBM, MLflow.
- Leakage check, committed before each slice's results, with inputs that leak on purpose and are caught.
- Results in `evals/results/quant/`; AI note `docs/ai-notes/volatility-forecasting.md`; `quant-verify` green (63 tests).
- No LLM and no paid run.

**Decisions** (all **Proposed**, waiting for you)
- [ADR 0044](decisions/0044-forecast-horizon-target-and-walk-forward.md),
  [0045](decisions/0045-garch-specification-var-method-and-backtest-gate.md),
  [0046](decisions/0046-lightgbm-model-selection-and-mlflow.md): GARCH recommended as the production model.

**AI concepts introduced / explained**
- Leakage, walk-forward validation, QLIKE, gradient boosting, model tracking (see the AI note).

**Open questions / blockers**
- The production model. DESIGN 6.3 and 7.2 differ from what is proposed (`var99`, `data_through`, no sentiment
  feature); DESIGN is not edited until you decide.

**Next session**
- Slice 5: `risk_forecasts` and the quant batch.

**Update (later the same day):** you chose GARCH and accepted the four settings: ADRs 0044-0046 accepted, the
sentiment feature (F3) still open. PLANNING has your new targets, the "AI experiments" block and the M6 LangGraph item.

---

## Session 30 — 2026-12-30 — M3 slice 1: portfolio data rules and daily prices

**Phase:** M3 / slice 1
**Goal:** Derive portfolio weights from prices and refresh prices in the morning pipeline.

**Done**
- V22 drops the stored weight; weights and daily moves are computed from quantity and close.
- `price-import` job: idempotent upsert, rejects a history that is shorter than the stored one.
- `morning-pipeline.yml`: download and import prices before news.
- `quant/README.md`: the Avast workaround for the local download.
- `./mvnw verify` green (747 unit, 223 integration, 1 JSON logging); `ui-verify` green.

**Decisions**
- [ADR 0042](decisions/0042-portfolio-data-rules.md) portfolio data rules,
  [ADR 0043](decisions/0043-price-refresh.md) price refresh (full history instead of the planned incremental mode).

**AI concepts introduced / explained**
- None: no AI in this slice.

**Open questions / blockers**
- The pipeline step has not run against Neon (`PIPELINE_ENABLED` is not set).

**Next session**
- Slices 2-4 (quant), on their own branches.

---

## Session 29 — 2026-12-30 — autonomy rules, AI notes, M3 start

**Phase:** process and documentation (branch `docs/autonomy-and-ai-notes`); M3 slice 1 starts on its own branch
**Goal:** Widen Claude's autonomy, write down every use of AI, update the plan.

**Done**
- CLAUDE.md and skills: new "Autonomy and approval" rules.
- `docs/ai-notes/`: 9 notes for M1 and M2.
- PLANNING: milestone targets, F3 backfill option, M4 tool calling and trajectory eval, M2 held-out set.
- Found: `master` local = GitHub (M2 is there, so session 27's "not pushed" no longer holds); the M3 planning commit was
  only on `docs/m3-plan`; `PIPELINE_ENABLED` is not set.

**Open questions / blockers** (found while writing the notes)
- ADR 0002 describes replay as a `ChatModel` decorator; the code uses an advisor (ADR 0015).
- ADR 0013 said to revisit injection screening before filings entered RAG; no decision found.
- ADR 0035 says two identical loads give identical results; ADR 0036 contradicts it.
- `research-retrieval/latest.md` and `baseline.json` show different reference values (0.579 vs 0.632).

---

## Session 28 — 2026-12-14 — M3 planning, embedding model comparison

**Phase:** M3 planning (written from git history on 2026-12-30)
**Goal:** Split M3 into slices and close the M1/M2 leftovers.

**Done**
- PLANNING: M3 split into 8 slices; M1/M2 leftover items ticked (commit `08e09a5`).
- Local embedding model comparison finished; DESIGN updated.
- The commit was pushed to `docs/m3-plan` but no pull request was opened, so `master` does not have it yet.

**Decisions** (link ADRs)
- Keep `nomic-embed-text` after the comparison ([ADR 0041](decisions/0041-embedding-model-comparison-keep-nomic.md)).

---

## Session 27 — 2026-12-13 — M2 slice 9b finished: judge calibration, answer prompt v3, README, skill; M2 merged

**Phase:** M2 / slice 9b (finished), M2 wrap-up, on branch `feat/m2-research`, merged into `master`
**Goal:** Calibrate the answer eval's judge, pass the faithfulness floor, finish 9b and merge M2.

**Done**
- Judge calibration (committed in `4d35318`): you labelled all 96 kept claims blind, with a throwaway
  one-claim-at-a-time HTML page (scratchpad, not in the repo). Agreement 0.948, chance 0.820, **kappa 0.710**: the
  judge (prompt v1) gates. All 5 disagreements: judge `PARTIAL`, you `SUPPORTED`.
- Answer prompt v2, then v3 (paid runs approved, 0.138 USD each, throwaway pgvector loaded like CI):
  - v2: claims say only what the passage text says: no form type or date from the source attribute, the passage's
    own period, scope and qualifiers, no unstated causes; few-shot claim "its annual report says" rewritten.
    SUPPORTED 0.903 but `REGRESSED`: answered (anchor retrieved) 23/25, -8 pp (allowed 5).
  - v3: v2 + still answer when the question names the period in other words. **`PASSED`**: SUPPORTED 0.934
    (85/91), UNSUPPORTED 0.011, answered (anchor retrieved) 24/25, "I don't know" 7/7. New `baseline.json`.
- README section "RAG: vector vs keyword vs hybrid" with the retrieval and answer results.
- `rag-retrieval` skill (`.claude/skills/rag-retrieval/`), listed in CLAUDE.md; DESIGN 17 row replaces `rag-eval`.
- PLANNING: 9b ticked; the unfinished embedding-model comparison (slice 4) moved to the M2 backlog line.
- `./mvnw verify` and `ui-verify` green; M2 merged into `master` (fast-forward, not pushed).

**Decisions** (link ADRs)
- Keep the judge although it is stricter than you; fix the answer prompt, not the judge or the floor (your calls);
  answer prompt v3 adopted. Recorded in [ADR 0040](decisions/0040-research-answer-eval.md).
- Embedding-model comparison deferred to the backlog so it does not block M2.
- RR1 (reranker) revisited as ADR 0037 asked: still none. Answered when retrieved is 24/25, so the misses are
  retrieval misses, and only 2 have their anchor in ranks 6 to 10.

**AI concepts introduced / explained**
- **Why kappa, not percent agreement:** with 89% SUPPORTED, two raters agree 82% of the time by chance; 94.8%
  agreement is only kappa 0.71 once that is removed.
- **Direction of disagreement matters:** a judge that errs strict blocks good changes now and then; one that errs
  lenient lets unfaithful answers through. For faithfulness, strict is the safer error.
- **Judge blind spots:** the answer model saw each passage's source attribute (form, date), the judge only its text,
  so claims built on the attribute looked unsupported. Either give both the same view or keep claims to the text.
- **Prompt side effects:** a faithfulness rule ("write the period as the passage does") made the model abstain on
  questions phrased differently. A regression gate on a second metric caught it; read the cases, not only the mean.

**Domain questions added** (also in PLANNING)
- None.

**Open questions / blockers**
- `xom-03` still abstains with its anchor retrieved; 10 of 38 answerable questions miss on retrieval.
- Not tested yet by hand: the 90 s SSE timeout and a real client disconnect (slice 8 item).

**Next session**
- M3 planning: split M3 into slices before its first session.

**Proposed commit message**
> feat(research): answer prompt v3 passes the calibrated judge (SUPPORTED 0.93); README RAG results, rag-retrieval skill

---

## Session 26 — 2026-12-12 — M2 slice 9b (first live run) and slice 10: Research UI

**Phase:** M2 / slice 9b (in progress) and slice 10, on branch `feat/m2-research`
**Goal:** Run the answer eval live for the first time; while the batches ran, build the Research screen.

**Done**
- Slice 9b, first live answer eval (approved, V1 skipped):
  - local throwaway pgvector container loaded like CI (110 filings, 2,295 chunks), profiles `job,eval`;
  - the first attempt failed with a 401 (old key, nothing billed), the second on a transient DNS failure before
    submit (nothing billed), the third ran;
  - result `NO_BASELINE`, gated floors met: "I don't know" 7/7, answered (anchor retrieved) 25/25, compliance
    refusals 0; judge (not calibrated, reported only): SUPPORTED 84/96 (0.875, below the 0.90 floor it will have),
    PARTIAL 12, UNSUPPORTED 0; validator kept 96/101 claims (4 ungrounded numbers, 1 quote not found);
    answered overall 29/38 (the 9 misses are retrieval misses: anchor not in the top 5);
  - cost 0.147 USD (answers 0.012, judge 0.135), below the 0.25 estimate;
  - `evals/results/research-answer/baseline.json` from this run; the blind sheet `latest-claims.csv` (96 claims) is
    ready for labelling.
- Slice 10, Research UI:
  - Backend: sources carry a nullable `url` (EDGAR document via `SearchHit.sourceUrl`, news article; null for the
    move), stored in the `sources` JSON, never in the prompt; `SourceResponse.url`, OpenAPI, generated types.
  - `lib/sse.ts` (WHATWG event-stream rules), `apiStream` (POST, `X-Correlation-ID`, problem responses before the
    stream), `useResearchStream` (started / step / answer / error, Stop = abort, "ended early").
  - `lib/research.ts`: citation numbering, the quote highlight matched like `Grounding.normaliseQuote` with a map
    back to the original text, entry-point questions.
  - `ResearchPage` (`/research`, nav entry): question + ticker, progress, answer with AI marker, confidence, removed
    claims, sources; citation side panel with the highlighted quote and an http(s)-only link; states for "I don't
    know", refused, 429, in-stream error, stopped.
  - Entry points on Portfolio positions and News items (prefilled, not submitted).
  - Tests: `sse.test.ts` (5), `research.test.ts` (6), `ResearchPage.test.tsx` (8), Portfolio/News link assertions;
    `JdbcChunkSearchIT`, `ResearchAnswerRepositoryAdapterIT` (url).
- DESIGN 7.3 (source url) and 15 (Research screen) updated.

**Decisions** (link ADRs)
- Source links: add `url` to the API rather than drop the links (your call; no ADR, an API field).
- "Suspected injection excluded" state moved to M5: the answer must record withheld sources first (your call).
- Entry points prefill the question but never submit it: asking costs a model call, so it stays the RM's click.
- The answer eval runs locally against a throwaway database, not the dev one, so the corpus matches CI (filings only).

**AI concepts introduced / explained**
- **SSE over fetch:** `EventSource` cannot POST a body or set headers, so the stream is read with `ReadableStream`
  and parsed by hand; events can arrive split anywhere, even inside a CRLF.
- **Reading a judge before calibration:** 12 PARTIAL verdicts and no UNSUPPORTED is a hint, not a fact, until your
  labels show the judge agrees with you (kappa).

**Domain questions added** (also in PLANNING)
- None.

**Open questions / blockers**
- Slice 9b is not finished: your labels for 30–50 claims (`evals/results/research-answer/latest-claims.csv`, column
  `label`: SUPPORTED / PARTIAL / UNSUPPORTED), then the calibration run, the README section and the `rag-retrieval`
  skill.
- If calibration shows the judge is right about the PARTIAL claims, SUPPORTED (0.875) misses its 0.90 floor once
  gated: the answer prompt, not the floor, would need to change (floors change only by ADR).

**Next session**
- Finish 9b with your labels: calibration, README section, `rag-retrieval` skill. Then M2 wrap-up (merge to master).

**Proposed commit message**
> feat(research): research screen with streamed progress, cited answer and highlighted sources; first answer eval baseline

---

## Session 25 — 2026-12-12 — M2 slice 9a: end-to-end answer eval, offline

**Phase:** M2 / slice 9a, on branch `feat/m2-research`
**Goal:** Settle RE3, then build the answer eval end to end without a live call: two Message Batches (answers,
judge), metrics, gate, reports, job and workflow, all tested with WireMock.

**Done**
- RE3 decided before code ([ADR 0040](decisions/0040-research-answer-eval.md)). Slice 9 split into 9a (offline,
  this session) and 9b (first live run, calibration, baseline). Demo research recordings moved to M6.
- Shared:
  - `AnthropicBatchRunner` (submit, await, cancel, stream results, text, tokens) with one SDK client bean and
    `briefwise.llm.batch.*`; `AnthropicBatchClassifier` now uses it (`AnthropicBatchClassifierIT` green).
  - `Rfc4180` CSV parse and write, moved from the news golden set reader.
- Judge prompt `prompts/research-judge/` v1: three verdicts, judge from the cited passages only, the stricter verdict
  when unsure, synthetic few-shot; version guard `JudgePromptTest`.
- Domain (pure): `JudgedClaim`, `AnswerCaseResult`, `Rate`, `AnswerEvalMetrics`, `AnswerEvalGate` (floors, 5 pp
  drop, comparability), `AnswerEvalBaseline`, `JudgeAgreement` (percent agreement, Cohen's kappa),
  `JudgeCalibration`, `EvalBatch` (completed / refused / incomplete); ports `BatchAnswerer`, `BatchClaimJudge`,
  `AnswerEvals`, `AnswerEvalReports`.
- `AnswerAssembly`: the answer pipeline (question gate, sources, validation, compliance) shared by production and the
  eval; `ResearchAnswerService` now uses it.
- `AnswerEvalService`: each golden case through the production steps, answers in one batch, kept claims judged in a
  second batch, metrics, calibration (judge floors gate only for a calibrated judge version), gate, reports.
- Adapters: `EvalBatchTemplate` (worst-case budget estimate, submit, wait, cancel, record at batch price),
  `AnthropicBatchAnswerer` (production prompt and settings, production replay key), `AnthropicClaimJudge`
  (Sonnet 5.5, UUID custom ids mapped back to claim keys), `NoBatchEvalModel` (refuses without Anthropic).
- Reports `evals/results/research-answer/`: `latest.json`, `latest.md`, blind `latest-claims.csv`,
  `latest-judge.csv`; `baseline.json` and `calibration/{labels,judge}.csv` read back.
- Job `research-answer-eval` (lock group `research-eval`); `ResearchFacade.evaluateAnswers()`.
- Workflow `rag-answer-eval.yml` (on demand + research prompts / golden set; never cancels a batch).
- Config: judge model `claude-sonnet-5-5`, budget `research-answer-eval` 1.00 USD/day, floors in `application.yml`.
- Tests: `AnswerEvalBatchIT` (5), `AnswerEvalServiceTest` (6), `FileAnswerEvalReportsTest` (4), `JudgePromptTest` (4),
  `Rfc4180Test`, `JudgeAgreementTest`, `AnswerEvalMetricsTest`, `AnswerEvalGateTest`, `JobServiceTest` (+1).
- DESIGN 10, 13.7 and 14 updated.

**Decisions** (link ADRs)
- [ADR 0040](decisions/0040-research-answer-eval.md):
  - code metrics plus a Sonnet 5.5 judge per kept claim;
  - floors fixed before the first run, plus a 5 pp baseline drop;
  - judge floors gate only once kappa >= 0.6;
  - Batch API;
  - batch code shared;
  - demo recordings moved to M6.
- Found while building and recorded in ADR 0040:
  - the budget is 1.00 USD/day, because the judge's worst-case estimate (~0.8) did not fit 0.50;
  - a case's search is filtered to its ticker only when it names exactly one company;
  - a question refused by the question gate counts as "I don't know";
  - a separate workflow file.

**AI concepts introduced / explained**
- **LLM-as-judge:** a second model grades each claim against its cited passages. It catches meaning errors that the
  quote check cannot, but it is only as good as its agreement with a human.
- **Self-preference bias:** a model tends to rate its own output higher, so the judge is a different, stronger model.
- **Cohen's kappa:** agreement corrected for chance. Two labellers who always say `SUPPORTED` agree 90% of the time
  but have kappa 0. A kappa of 0.6 or more counts as substantial.
- **Floors vs baseline drop:** floors are absolute acceptance criteria set before the numbers are seen. The drop
  catches a regression that is still above the floor.
- **First-attempt eval:** no re-ask in the eval, so it measures the prompt itself, not the retry.

**Domain questions added** (also in PLANNING)
- None.

**Open questions / blockers**
- Nothing has run live yet. The cost estimate (~0.25 USD per run) and the floors are untested until slice 9b.
- The eval database has filings only, so the daily move and news parts of the prompt are not evaluated (ADR 0040).

**Next session**
- M2 slice 9b:
  - the first live run (ask first, about 0.25 USD);
  - label 30–50 claims from `latest-claims.csv`; kappa;
  - commit `baseline.json`;
  - README section;
  - the `rag-retrieval` skill.

**Proposed commit message**
> feat(research): end-to-end answer eval with an LLM judge over the Batch API, gated on floors and a baseline

---

## Session 24 — 2026-12-12 — M2 slice 8: research answer over SSE

**Phase:** M2 / slice 8, on branch `feat/m2-research`
**Goal:** Settle ST1, then stream the cited research answer as progress steps and one validated final answer.

**Done**
- ST1 decided before code ([ADR 0039](decisions/0039-research-answer-sse-streaming.md)).
- Domain: `AnswerStep` (stage, elapsed, source counts only on `SOURCES_FOUND`) and the listener port
  `AnswerProgress` (with `NONE`).
- `ResearchAnswerService`:
  - reports `started(id)`, then `RETRIEVING`, `SOURCES_FOUND`, `ANSWERING`, `VALIDATING`, `COMPLIANCE`, and logs
    each step with ms since the start. A step that does not happen is skipped.
  - `checkCanAsk`: the question, then, unless the question gate refuses it, the query embedding budget and the
    answer budget (with the chat model).
- New pre-check methods:
  - `ResearchAnswerer.ensureAvailable` (LLM: budget; no chat model: 503);
  - `QueryEmbedder.ensureAvailable` (Ollama: budget; replay and the test fake: nothing);
  - `FilingSearchService.ensureAvailable`.
- `ResearchFacade.ask(AskRequest, AskProgress)` + `checkCanAsk`; views `StepView`, `SourceCountView`.
- `ResearchStreamController`: `POST /api/research/answers/stream`.
  - The pre-check runs, then an `SseEmitter`. The work runs on a virtual thread with the request's correlation ID.
  - Events are `started`, `step`, then exactly one `answer` or `error`.
  - A failed send marks the client gone, and the work goes on. A timeout sends `error` 504 (90 s,
    `briefwise.research.stream.timeout`).
- Tests:
  - `ResearchStreamControllerIT` (4, the same context as `ResearchAnswerFacadeIT`);
  - `ResearchAnswerServiceTest` (+5);
  - `AnswerStepTest`.
- `docs/api.http`; OpenAPI `oneOf` event schemas on `text/event-stream`; `ui` types regenerated, typecheck clean.
- DESIGN 6.2 (`research` facade methods) and 7.3 (streaming, as built) updated.

**Decisions** (link ADRs)
- [ADR 0039](decisions/0039-research-answer-sse-streaming.md):
  - progress steps + one validated answer, never unvalidated tokens;
  - pre-check before the stream; later failures are `error` events;
  - a disconnect finishes and stores;
  - `SseEmitter` on a virtual thread, 90 s.
- The `answer` event is the plain response JSON. It has no `correlationId`, which the header carries, so it equals
  `GET /answers/{id}`.

**AI concepts introduced / explained**
- **SSE (Server-Sent Events):** a one-way `text/event-stream` HTTP response of named events. It is simpler than
  WebSockets when only the server talks.
- **Streaming after validation vs token streaming:** the trade-off between time to first text and showing
  unchecked model output. Compliance wins here.
- **Pre-check vs gate:** the budget is checked once before the stream, so the status code can still be 429. The
  real gate before each call stays; a race shows up as an in-stream 429.
- **Virtual threads (Java 21+):** cheap threads for blocking I/O. The MDC is thread-local, so the correlation ID has
  to be copied to the worker thread.

**Domain questions added** (also in PLANNING)
- None.

**Open questions / blockers**
- The 90 s timeout and a real client disconnect have no automated test, because MockMvc does not run async timeouts.
  Check them by hand in slice 10 (PLANNING slice 8, open item).
- In replay mode with the `research-answer` budget used up, the pre-check refuses (429) a question whose answer is
  recorded and would replay for free. The input is not known before retrieval. Live budgets only grow with live
  calls, so the demo is not affected.
- Virtual threads have no concurrency cap. The daily budget is the cap until login and rate limits arrive (M4).

**Next session**
- M2 slice 9: end-to-end RAG eval. Start with RE3 (answer metrics, judge model or claim-level checks only, judge
  calibration, CI threshold).

**Proposed commit message**
> feat(research): stream the cited answer over SSE as progress steps and one validated answer

---

## Session 23 — 2026-11-30 / 2026-12-01 — M2 slice 7: cited research answer (non-streaming)

**Phase:** M2 / slice 7, on branch `feat/m2-research`
**Goal:** Settle A1 to A4, then build "why is X down?": sources, one LLM call, claim validation in code, the
compliance check, storage and REST.

**Done**
- A1 to A4 decided before code ([ADR 0038](decisions/0038-research-cited-answer.md); "as built" update 2026-12-01).
- 2026-11-30 (not logged that day):
  - prompt `prompts/research-answer/` with two synthetic few-shot examples;
  - pure domain: `AnswerValidator`, `Grounding`, `ConfidencePolicy`, `ResearchSources`, `ResearchAnswer`;
  - adapters: `LlmResearchAnswerer` + `NoChatModelResearchAnswerer`;
  - Flyway V21 `research_answers` + `ResearchAnswerRepositoryAdapter`;
  - `NewsFacade.getRecentNews`, `ComplianceFacade.checkQuestion` (`QuestionRules`), `AiopsFacade.willReplay`;
  - the WireMock and replay ITs.
- 2026-12-01:
  - `ResearchAnswerService` behind the port `ResearchAnswers`. The order: question gate, search (rewritten, top 5),
    then news + daily move when exactly one company is known, the answer, validation, compliance, store.
  - New ports and adapters: `AnswerCompliance`, `ResearchNews`, `DailyMoves`, `UntrustedContentScreen.screenNews`.
  - `FilingSearchService.find` also returns the tickers the rewriter found.
  - `ResearchFacade.ask / getAnswer` and `ResearchAnswerController`: `POST /api/research/answers`,
    `GET /api/research/answers/{id}`.
  - The adapter no longer defers a stop:
    - a used-up budget is `UsageLimitExceededException` (429);
    - a replay miss is `ReplayMissException` (422);
    - no chat model is the new shared `FeatureUnavailableException` (503).
  - Config `briefwise.research.answer.{news-window 7d, confidence 0.781 / 0.684}`.
  - The daily move sentence prints `190.00`, not the stored `190.000000`.
  - `createdAt` is truncated to microseconds, so a reload equals the answer returned.
  - Tests:
    - new: `ResearchAnswerServiceTest` (13), `ResearchAnswerFacadeIT` (4: live via WireMock, then replayed; refused;
      404 / 400), `ResearchAnswerControllerIT` (5: refused + reload, 400, 404, 429, 422);
    - added to: `FilingSearchServiceTest` (+1), `ResearchSourcesTest` (+1);
    - `LlmResearchAnswererIT` and `ReplayResearchAnswerIT` now expect the exceptions.
  - `docs/api.http` research answer section; `docs/openapi.json` (+195 lines, additive; controller methods named
    `askQuestion` / `getAnswer` so the portfolio `get` operationId stays) and `ui/src/api/schema.d.ts` regenerated;
    UI typecheck and lint green.
  - DESIGN 6.2, 6.3, 7.3 (as built) and 13.7 (cost row) updated.
- Build: `./mvnw verify` green on 2026-12-01: 706 unit tests, 210 + 1 integration tests (incl. `ArchitectureTest`,
  `OpenApiSpecIT`, `JsonLoggingIT`).

**Decisions** (link ADRs)
- [ADR 0038](decisions/0038-research-cited-answer.md), your picks:
  - A1: Haiku 5.5, effort low, 2048 tokens, 0.05 USD/day;
  - A2: up to 5 filings + 3 news (7 days) + the daily move;
  - A3: claim-level validation, confidence derived in code;
  - A4: compliance check, stored answers, no disclaimer, budget gate for live calls only.
- 2026-12-01 (yours):
  - confidence thresholds 0.781 / 0.684 (eval extremes, so most answers are MEDIUM);
  - `ask(question, ticker?)`;
  - any compliance violation refuses the whole answer;
  - the `research-answer` recording run moved to slice 9.
- 2026-12-01 (mine, in the ADR update, please check):
  - budget and replay-miss stops are exceptions (429 / 422), not deferrals;
  - no chat model gives 503;
  - amounts in the move sentence lose their padding zeros.

**AI concepts introduced / explained**
- Grounded generation with claim-level citations: the model writes claims with source ids and verbatim quotes, and code
  checks each one, so a made-up citation, quote or number cannot reach the RM.
- Validation versus re-asking: structurally invalid output is re-asked once, while a claim that fails validation is
  dropped, never re-asked (a re-ask would invite the model to make up a better-looking claim).
- Derived confidence rather than self-reported confidence: models are poorly calibrated, so confidence comes from
  measured signals (the share of claims kept and the top retrieval similarity). The answerable and unanswerable
  similarity ranges overlap, which is why most answers land on MEDIUM.
- Refusing in code before the model (forecast and advice questions) costs nothing and cannot be talked around by the
  prompt.
- Replay keys depend on the exact prompt data: any source change (a new daily close) means a new key, so recordings
  only replay against a pinned snapshot.

**Domain questions added** (also in PLANNING)
- 2026-12-01: refused answers keep their rejected claims only in the generation log. Store them?
- 2026-12-01: answer replays need byte-identical sources, but the daily move changes daily. Pin it in the demo?
- 2026-12-01: news is screened twice (classification and answer). Reuse the stored result?

**Open questions / blockers**
- None blocking. The demo cannot replay research answers until the slice 9 recordings exist.
- Test note: the test profile's 2 s Anthropic timeout made one IT flaky on a cold JVM. `ResearchAnswerFacadeIT` now
  uses 10 s. Other LLM ITs share the 2 s; watch them.
- Build note: on this machine run `.\mvnw.cmd` from PowerShell with the TLS environment set. Git Bash `./mvnw` cannot
  download Maven, and a `| tail` pipe hides that failure.

**Next session**
- M2 slice 8: SSE streaming. Start with ST1 (progress events plus one validated final answer, vs streaming tokens
  before validation).

**Proposed commit message**
> feat(research): cited answer to "why is X down?" with claim validation, compliance gate and audit storage

---

## Session 22 — 2026-11-29 — M2 slice 6: deterministic query rewriting adopted, reranking deferred

**Phase:** M2 / slice 6, on branch `feat/m2-research`
**Goal:** Settle Q1 (query rewriting) and RR1 (reranking), build what they pick, and measure each with the eval
on and off.

**Done**
- Q1 and RR1 decided before code ([ADR 0037](decisions/0037-deterministic-query-rewriting.md)).
  - First, every golden anchor was mapped to its filing date. Most of the 17 misses ask about a period, and their top
    hits are the same company's press releases from other quarters.
  - Q1: deterministic rewriting. RR1: no reranker for now.
- Domain (pure):
  - `CompanyAliases`: whole-word names; symbols of 3+ letters, upper case only.
  - `FiscalCalendar`: year-end month; a 52/53-week year ending on day <= 7 counts as the month before.
  - `PeriodResolver` / `PeriodWindow`:
    - a *reporting* window (end + 1 .. end + 75 days) for completed quarters and fiscal years;
    - an *event* window (start .. end + 7 days) for months, seasons and the current period;
    - both capped at as-of;
    - no window for vague, future or conflicting phrases.
  - `QueryRewriter` / `RewrittenQuery`: filters the caller set win, and the question text is never changed.
  - `SearchQuery.filedUntil`.
- Wiring:
  - Port `FiscalCalendars` -> `JdbcFiscalCalendars` (latest stored 10-K's period of report).
  - `ChunkRetriever.rewrite / retrieve(RewrittenQuery)`: an empty narrowed search falls back to the caller's query.
  - `FilingSearchService` rewrites as of today and logs "Query rewritten: ...".
  - `filed_at <=` on both search sides.
  - Config `briefwise.research.rewrite.{enabled, aliases}` (30 stocks) and `briefwise.research.eval.as-of`
    2026-11-29.
- Eval:
  - Every method runs with rewriting off and on, in both filter modes.
  - Gated: the configured method and rewrite pair.
  - `rewrite` is in `latest.json` and the baseline (a missing field means off). Comparison keys are like
    `VECTOR+REWRITE`, and each miss shows a `rewritten` line.
  - The gate names a rewrite change.
- Tests:
  - New: `PeriodResolverTest` (42), `FiscalCalendarTest` (9), `CompanyAliasesTest` (16), `QueryRewriterTest` (4),
    `JdbcFiscalCalendarsIT` (2).
  - Added to: `SearchQueryTest` (+1), `FilingSearchServiceTest` (+3), `RetrievalGateTest` (+1),
    `FileRetrievalReportsTest` (+1), `RetrievalEvalServiceTest` (rewrite axis), `JdbcChunkSearchIT` (date upper bound
    on both sides).
  - `docs/api.http` has a rewritten search.
- Eval run (2026-11-29, cost 0):
  - Throwaway DB loaded fresh from the snapshots (`job,eval`, 110 filings, 2,295 chunks), dropped afterwards.
  - Filtered numbers:

  | Method | Rewrite off: recall@5 / MRR@10 | Rewrite on |
  |---|---|---|
  | Vector | 0.579 / 0.395 | **0.632 / 0.472** |
  | Keyword | 0.184 / 0.121 | 0.316 / 0.206 |
  | Hybrid | 0.329 / 0.209 | 0.487 / 0.302 |

  - Fixed: `aapl-03` ("in November") and `jpm-02` ("Q3").
  - Now at rank 1: `aapl-04`, `msft-01`, `pg-03`.
  - No case got worse.
  - `none-03` (Tesla, no filings) fell back to the original query.
- Adopted: rewriting on by default. The new `baseline.json` is `VECTOR+REWRITE`, filtered recall@5 0.632 (gate
  `PASSED`, change named). The eval README has a "Query rewriting" section.

**Decisions** (link ADRs)
- [ADR 0037](decisions/0037-deterministic-query-rewriting.md), your picks:
  - Q1 deterministic, with the fiscal year-end taken from the latest stored 10-K.
  - A config alias map.
  - Two window kinds.
  - The eval's as-of set in config.
  - RR1 deferred.
- After the eval (yours): rewriting adopted, new baseline.
- Keyword / hybrid tie order: log only (yours).

**AI concepts introduced / explained**
- Query rewriting: a deterministic rewriter versus an LLM one (cost, latency, replayability).
- Rewriting only *narrows* the search with metadata, so the query embedding is unchanged, while an LLM rewrite
  would need new recorded vectors.
- Reranking:
  - a bi-encoder (embedding question and passage separately) versus a cross-encoder or LLM reranker (reading both
    together);
  - a reranker can only reorder candidates, so it pays only for near misses.
- Precision through metadata filters: the "right company, wrong quarter" failure.
- Fallback when narrowing empties the result.
- Eval bias: rules written with the golden set in view give an upper bound; held-out cases fix that.

**Domain questions added** (also in PLANNING)
- 2026-11-29: Keyword and hybrid ties break by random chunk ids, so their numbers differ between fresh loads.
  Deterministic chunk ids? Open (log only for now).
- 2026-11-29: Fiscal phrases need a stored 10-K, so XOM's quarters are not rewritten. Fall back to calendar
  quarters? Open (minor).

**Open questions / blockers**
- DESIGN updated (with your OK): 7.3 pipeline (deterministic rewriting, rerank deferred); 8 new "Query rewriting"
  row, "Reranking" and "Retrieval" rows.
- Held-out golden cases with new period wordings are needed before any phrase is added (`new-eval-case`).
- Still open from earlier:
  - the qwen3 embedding comparison (ADR 0028);
  - the first `workflow_dispatch` of `rag-eval.yml`;
  - HNSW load drift.

**Next session**
- Slice 7, the cited answer, with decisions A1 to A4 first. `ResearchFacade.ask` uses the rewritten search.
- Or the qwen3 comparison first. If the model changes, re-run the comparison (cost 0).

**Verify:** `./mvnw verify` green on 2026-11-30 (622 unit incl. `ArchitectureTest`, 180 IT, 1 JSON logging IT). No
UI or API contract change, so no type regeneration.

**Proposed commit message**
> feat(research): deterministic query rewriting (company names, period -> filing dates), adopted after the eval

---

## Session 21 — 2026-11-29 — M2 slice 5: hybrid search measured (vector stays)

**Phase:** M2 / slice 5, on branch `feat/m2-research`
**Goal:** Add a keyword side and reciprocal rank fusion, measure vector vs keyword vs hybrid on the golden set, and
adopt hybrid only if it wins.

**Done**
- H1 settled before code (ADR 0036). Neon retired `pg_search` on 2026-09-21. Its BM25 successor `lakebase_text`
  exists only on Neon, not in the pgvector image used locally and in CI. So the engine is Postgres full-text search.
- V20: a generated `search_text tsvector` column on `research_chunks`, plus a GIN index. Postgres fills it on insert,
  so ingest and the vector snapshots are unchanged.
- Domain:
  - `SearchMode` is now `VECTOR | KEYWORD | HYBRID`; the old `ANN | EXACT` is renamed `VectorScan`.
  - `SearchPolicy` holds the default mode, the candidates per side (at least 20) and the RRF k.
  - `HybridRanker` is pure RRF. Ties go to the better single rank, then the chunk id as text (unsigned order, like
    Postgres; see the session 20 UUID note).
- Search:
  - Port `ChunkSearch.nearest / keyword` with an explicit limit. Keyword hits carry cosine similarity too, so every
    mode shows the same number.
  - `JdbcChunkSearch.keyword` turns the question into an OR of its stemmed lexemes (`to_tsvector('english', …)`). Each
    lexeme is quoted, so input is never parsed as tsquery syntax. Results are ranked by `ts_rank_cd`, ties by chunk id.
  - `ChunkRetriever` is shared by the search service and the eval, so the eval measures exactly what users get.
  - `searchFilings` and `GET /api/research/search` take an optional `mode` (case-insensitive; unknown -> 400). The
    default comes from `briefwise.research.search.mode` (`vector`).
- Eval:
  - Every case now runs with all three methods in both filter modes.
  - The configured method is gated. `latest.json` gains `method` and `comparison`, `latest.md` an "All search
    methods" table. A baseline without `method` counts as `VECTOR`, and a method change is named in the gate message.
- Tests:
  - `HybridRankerTest` (5).
  - `FilingSearchServiceTest` (4: one per mode, plus replay miss).
  - `RetrievalEvalServiceTest` (all methods, hybrid candidates 50).
  - `RetrievalGateTest` (+1, method named).
  - `FileRetrievalReportsTest` (+1, old baseline = vector).
  - `JdbcChunkSearchIT` (+4):
    - an OR match ranked by matched words, through the same filters;
    - "impairments" / "4.2 billion" found by full text while the hashing vector ranks another chunk first;
    - stopword-only and tsquery-syntax questions;
    - the GIN plan.
  - `ResearchFacadeIT` (hybrid never returns the suspected EX-99.1; unknown mode) and `ResearchControllerIT` (+1).
  - Targeted tests green, including `ArchitectureTest`.
- OpenAPI spec (+1 optional query parameter) and UI types regenerated. UI typecheck, lint, 41 tests and build green.
  `docs/api.http` has hybrid (200) and unknown-mode (400) requests.
- Eval run (2026-11-29, cost 0). A throwaway DB was loaded fresh from the snapshots (`job,eval`, as in CI: 110
  filings, 2,295 chunks), then dropped. Filtered recall@5:

  | Method | recall@5 | MRR@10 |
  |---|---|---|
  | Vector | 0.579 | 0.395 |
  | Keyword | 0.184 | 0.124 |
  | Hybrid | 0.303 | 0.219 |

  Gate `PASSED` (vector vs baseline +0.0000).
- Why hybrid loses (case aapl-01, inspected in SQL):
  - Without IDF, boilerplate that repeats "Apple / product / fiscal year" ranks first (`ts_rank_cd` 2.4), and the
    company name is in every chunk once the ticker filter is on.
  - Golden questions are paraphrases by design (ADR 0034 no-copy rule).
  - RRF gives the weak list the same weight as the strong one.
- Found: ANN recall@5 0.996 (was 1.000). In none-03 the index missed the exact rank-5 chunk (0.6209 vs 0.6208), so two
  fresh loads can build slightly different HNSW graphs. No gated number moved.
- README `evals/results/research-retrieval/` updated: methods, comparison table, determinism caveat.

**Decisions** (link ADRs)
- [ADR 0036](decisions/0036-hybrid-retrieval.md) H1: Postgres FTS, RRF k = 60, OR of lexemes, 50 per side, filters on
  both sides. After the eval (your call): vector stays the default and the baseline is unchanged. Keyword and hybrid
  stay as measured modes for slice 6.
- HNSW load drift: logged, not acted on (yours); revisit if a CI run flips.

**AI concepts introduced / explained**
- Lexical vs semantic retrieval. BM25 (TF saturation, IDF, length normalisation) vs Postgres `ts_rank_cd` (cover
  density, no IDF).
- Stemming and stopwords (`english` config). Why AND-style `plainto_tsquery` fails on full questions.
- Reciprocal rank fusion: rank-only, no score normalisation, k flattens the head. Its weakness: equal weight for a
  weak list.
- A negative result is a result: measured, recorded, and the cheaper default kept.
- Eval bias: a paraphrase-only golden set penalises lexical search (realistic for RMs, but worth knowing).

**Domain questions added** (also in PLANNING)
- 2026-11-29: HNSW graphs differ between fresh loads. Gate on exact, raise `ef_search` in the eval, or accept? Open.

**Open questions / blockers**
- Embedding model comparison (ADR 0028): qwen3 still unfinished (`~/briefwise-cmp/run.sh qwen`). If the model
  changes, re-run the three-mode comparison (cost 0).
- DESIGN updated (with your OK): 8 Retrieval row (vectors decided, hybrid measured, ADR 0036), 7.3 pipeline, 6.2 package comment.
- First `workflow_dispatch` of `rag-eval.yml` still not tried.

**Next session**
- Either finish qwen3 and the embedding model decision, or slice 6 (Q1 query rewriting, RR1 reranking). Rewriting
  can strip company names from the keyword query, the first revisit of ADR 0036.

**Verify:** `./mvnw verify` green on 2026-11-29 (545 unit incl. `ArchitectureTest`, 178 IT, 1 JSON logging IT) after bumping `FlywayBaselineIT` to 20 migrations; UI typecheck, lint, 41 tests, build green after the type regeneration.

**Proposed commit message**
> feat(research): keyword and hybrid search, measured against vectors (vector stays default)

---

## Session 20 — 2026-11-28 — M2 slice 4: RAG golden set and vector retrieval baseline (model comparison open)

**Phase:** M2 / slice 4, on branch `feat/m2-research`
**Goal:** Golden set, `searchFilings`, a deterministic retrieval eval with a CI gate, and the local model comparison.

**Done**
- Slice planned; two items the PLANNING list missed added (query-embedding replay per ADR 0029, ANN recall per
  ADR 0030).
- `evals/rag_golden.json`: 45 cases (32 answerable, 6 multi-ticker, 7 unanswerable), drafted by Claude from the
  filing snapshot before any search code; provenance in `evals/labelling/README.md`. `RagGoldenSetTest` (6): ids,
  case mix, anchors per kind, every ticker covered (added with the alternatives rule), every span found in its section (NFC + whitespace) with the right ticker, 8–40 words,
  no 4-word run copied into the question. Review sample (15): aapl-01, amzn-02, msft-03, msft-04, nvda-01, nvda-04,
  jpm-02, jpm-04, jnj-03, ko-01, pg-02, xom-02, multi-02, multi-06, none-05; accepted 15/15 by you.
- Query embeddings (ADR 0028/0029): port `QueryEmbedder` (`model`, `prefix`, `live`, `embed`), provider `ollama |
  replay` (`hashing` fake in tests); Ollama client factored out of the document embedder
  (`OllamaEmbeddingClients`); live calls budget-gated (`research-query`) and logged, replay neither (decided
  2026-11-28: nothing called, nothing spent); fixtures `evals/replay/embeddings/{model}.jsonl` with the key recomputed
  on read; job `record-query-embeddings` embeds only unrecorded golden questions (re-embedding would move the eval).
  Golden set read by `JsonRagGoldenSet` (`briefwise.research.eval.golden-path`). Targeted tests green (72 unit incl.
  `ArchitectureTest`; `ResearchFacadeIT`, `JsonLoggingIT`).
- Search: `ResearchFacade.searchFilings` over `JdbcChunkSearch` (ADR 0030 SQL moved out of the IT; inner query keeps
  the HNSW shape, outer query joins provenance and breaks ties by chunk id); `EXACT` mode (`enable_indexscan = off`)
  for ANN recall. Found on the way: Java's `UUID.compareTo` is signed and disagrees with Postgres' unsigned uuid
  order (a flaky tie-order assert) -> compare the hex text; keep this in mind wherever Java re-sorts chunk ids.
- Retrieval eval (ADR 0035): anchors resolved to chunk ids before any search (unresolved -> run fails), each question
  embedded once and searched top 10 in `UNFILTERED` / `FILTERED` x `ANN` / `EXACT`; recall@5 (gated, filtered),
  hit@5, MRR@10, nDCG@10 (a relevance group credited once), ANN recall@5, top-1 similarity answerable vs unanswerable;
  `RetrievalGate` with the ADR 0022 verdicts; reports `latest.json` (full precision = baseline format) / `latest.md`
  (table, misses with top passages); job `research-retrieval-eval`. The report records `queryProvider` (`replay` |
  `live`): only replay runs are deterministic. Targeted tests green (incl. `ResearchFacadeIT` end to end on the test
  snapshot).
- First run (2026-11-28, local, cost 0):
  - **Setup:** Compose containers had exited (Docker restart); started Postgres + Ollama.
  - **Recording:** 45 query vectors recorded (31 s, 875 tokens, 45 `research-query` log rows).
  - **First eval:** filtered recall@5 0.408, ANN recall@5 1.000.
  - **Two findings:**
    - The corpus drifted with the calendar: a fresh snapshot load selected 108 of 110 filings (two Nov 2025 8-Ks
      aged out of the 365-day window), which changed 6 case results. Fixed by
      `briefwise.research.ingest.as-of: 2026-11-15` in the `eval` profile (`FilingSelectionPolicy` pins the
      lookback and ignores later filings; `FilingSelectionPolicyTest` +1).
    - About half the misses were valid passages in another filing, so we pooled: 12 extra anchors accepted, and
      anchors of one company became alternatives (recall@5 = companies covered, `AnchorResolver.groups`).
  - **Determinism:** two independent pinned loads and the local database give identical reports (HNSW random
    levels do not show at 2,295 rows, `ef_search` 100).
  - **Result:** filtered recall@5 0.579, hit@5 0.605, MRR@10 0.395, nDCG@10 0.438, 17 misses.
  - **For slice 7:** unanswerable top-1 similarity (max 0.781) overlaps answerable (min 0.684), so there is no
    similarity threshold for "I don't know".
  - **For slices 5/6:** the remaining misses retrieve boilerplate (forward-looking statements, "About" blocks,
    brand lists) and earnings-release headlines ahead of the 10-K / 10-Q explanation.
  - `baseline.json` written (filtered recall@5 0.5789); a re-run against it `PASSED` (+0.0000); throwaway databases
    dropped.
- CI `rag-eval.yml`: retrieval job from `app/` with `job,eval`, run locally the same way (no `local`, no API key,
  no Kafka) before writing it. `evals.yml` PR comment moved from `--edit-last` to a hidden marker, because two evals
  would overwrite each other's comment. Both files parse (js-yaml). First GitHub run on PR #37 (2026-11-29): `PASSED`,
  filtered recall@5 0.5789 vs 0.5789, 1 min 51 s, PR comment by marker; PR #37 merged (rebase).
- Endpoint `GET /api/research/search` (`ResearchController`): ticker and form filters are repeatable, filedFrom is a
  date, topK is 1..20. A replay miss now maps to 422 in the shared handler (decided 2026-11-28, applies app-wide;
  the news adapters still catch their own misses). OpenAPI spec and UI types regenerated; UI checks green.
- Skill `new-eval-case`: RAG section (case format, span / no-copy rules, alternatives per company, unanswerable
  cases, pooling and its bias, re-recording query embeddings, re-baselining, pinned `as-of`); description now
  triggers on RAG golden cases.
- Model comparison (ADR 0028), 2026-11-29, throwaway databases, live Ollama on both sides, same pinned corpus:
  - New property `briefwise.research.embedding.request-dimensions` (default `false`): sends `dimensions` to Ollama
    for a Matryoshka cut (qwen3: 1,024 -> 768). WireMock test that it is sent only when requested.
  - Prefixes from the model cards: embeddinggemma-2 `title: none | text: ` / `task: search result | query: `;
    qwen3 none / `Instruct: Given a web search query, retrieve relevant passages that answer the query\nQuery:`.
  - embeddinggemma-2 (filtered): recall@5 0.618 (nomic 0.579), hit@5 0.658 (0.605), MRR@10 0.423 (0.395),
    nDCG@10 0.473 (0.438), ANN recall 1.000; ingest 157 min (nomic 74), 1.3 GB model; its tokenizer counts ~1.23x
    jtokkit, 21 batches over the ADR 0027 budget (warned, nothing cut). 10 of 38 cases flipped (+4 and two halves
    won, 3 and a half lost): net +1.5 cases, not a clear win; pooling favours nomic. Unanswerable top-1 max 0.767
    still above answerable min 0.720.
  - qwen3-embedding:0.6b: not run to the end. The background run was stopped for low memory (16 GB machine);
    33 of 110 filings are in `briefwise_cmp_qwen` and the next ingest skips them. Script, gemma vectors and reports
    outside the repo in `~/briefwise-cmp/` (`run.sh qwen` resumes); nothing committed from the comparison.
- DESIGN updated (with your OK): 6.2 research facade methods, 8 retrieval row (vector baseline), 10 RAG row
  (dataset, metrics, gate), 13.3 query-embedding replay and 422, 14.2 `rag-eval.yml` row, `evals.yml` marker
  comment, `ci.yml` "golden-set checks" instead of "deterministic evals", 17 `rag-eval` skill note. The 8 embedding
  model row waits for the comparison.

**Decisions**
- [ADR 0034](decisions/0034-rag-golden-set.md) RE1 RAG golden set.
- [ADR 0035](decisions/0035-retrieval-metrics-and-gate.md) RE2 retrieval metrics and gate (comparable on golden set
  only, as ADR 0022).
- After the first run (both amended in place, not yet committed): anchors of one company are alternatives and
  recall@5 counts companies; pooling of misses with your judgment; eval corpus pinned by
  `briefwise.research.ingest.as-of`.
- Replay miss -> HTTP 422 with `feature` (no ADR: an API convention, recorded here and in `ApiExceptionHandler`).

**AI concepts introduced / explained**
- Golden-set bias from drafting questions out of the source text; the no-copy rule against it.
- recall@k, hit@k, MRR, nDCG; relevance groups (alternative anchors of one company).
- Pooling (TREC) and pooling bias: labels found through one system favour that system.
- ANN vs exact recall (HNSW vs `enable_indexscan = off`); determinism of a small HNSW index.
- Asymmetric embedding (query vs document prefixes); record/replay of query vectors.
- Matryoshka embeddings: the first N numbers are a usable smaller embedding (`dimensions`, renormalised).
- Similarity thresholds for "I don't know": the answerable and unanswerable top-1 ranges overlap.

**Domain questions added** (also in PLANNING)
- None.

**Open questions / blockers**
- Embedding model: keep nomic or switch to embeddinggemma-2, decided after qwen3 (new ADR if switched; otherwise
  ADR 0028 gets a "compared" update; then DESIGN 8 embedding row).
- First `workflow_dispatch` of `rag-eval.yml` (possible now that it is on `master`) not tried yet.
- Throwaway databases `briefwise_cmp_gemma` / `briefwise_cmp_qwen` stay until the comparison is done.

**Next session**
- Finish qwen3 (`bash ~/briefwise-cmp/run.sh qwen`, ~5 h on CPU, run with little else open), decide the model, ADR, DESIGN 8 row,
  drop the comparison databases. Then slice 5 (hybrid retrieval) against the baseline.

**Verify:** `./mvnw verify` green on 2026-11-29 (536 unit incl. `ArchitectureTest`, 173 IT, 1 other); UI checks green
after the type regeneration.

**Proposed commit message**
> feat(research): RAG golden set, vector search and a gated retrieval eval

---

## Session 19 — 2026-11-15 — M2 slice 3: chunking, embeddings, vector store (in progress)

**Phase:** M2 / slice 3, on branch `feat/m2-research`
**Goal:** Chunk, embed and store the filing sections in pgvector, with a committed vector snapshot.

**Done**
- Decisions C1, V1, V2, V3 recorded (`bfd460f`).
- jtokkit 1.1.0 declared; domain `Chunker` (section-bounded recursive split, overlap of whole sentences, table rows
  kept, tail merge), `ChunkHeader`, `ChunkingPolicy`; ports `TokenCounter`, `DocumentEmbedder`, `ChunkRepository`,
  `VectorSnapshotWriter`; `FilingChunkService` called by the ingest (suspected sections never chunked; unchanged
  filings re-chunked only when stale).
- `OllamaDocumentEmbedder` (own `OllamaApi` with timeouts, batch 16, retry on 5xx / I/O / timeout, `truncate: false`,
  budget gate + usage per batch); `SnapshotDocumentEmbedder` + `FileVectorSnapshotWriter`; test-only
  `HashingDocumentEmbedder`.
- Flyway V19 `research_chunks` + HNSW; the planned B-tree on `embedding_model` dropped
  ([ADR 0031](decisions/0031-no-btree-index-on-embedding-model.md)); V19 had only run locally, so it was changed in
  place and the local table re-created.
- Live Ollama checked (0.40.5, `nomic-embed-text:v1.5`): 768 dims, vectors L2-normalised, an over-long input gets
  HTTP 400 "the input length exceeds the context length" with `truncate: false`.
- First local ingest (`local`, job runner `filing-ingest`, `source=ollama`): 110 filings, 204 sections, 0 suspected,
  **2,295 chunks** (estimate ~2,300); jtokkit 954,908 tokens vs the model's 1,004,549 (+5 %); average 416, max 586
  tokens per chunk (a merged tail); no token warning; 215 batches, 4,358 s embedding on CPU (~1.9 s per chunk),
  74 min wall. `research_chunks` 22 MB incl. HNSW 9 MB; local database 44 MB.
- Vector snapshot `data/embeddings/nomic-embed-text_v1.5/`: `vectors.f32` 7,050,240 bytes + `index.json` 445 KB.
  Reloaded into an empty V19 with `source=snapshot`: 2,295 chunks matched by text hash, 0 model calls, 96 s.
- D1 revisit measured (`evals/labelling/d1_embedding_similarity.py`, prints aggregates only: Finnhub data) and
  decided (ADR 0032).
- Tests: `ChunkerTest` (10), `ChunkHeaderTest`, `PgVectorTextTest`, `OllamaDocumentEmbedderTest` (6, WireMock),
  `VectorSnapshotRoundTripTest` (5), `ChunkRepositoryAdapterIT` (3), `FilingIngestServiceTest` (+5),
  `ResearchFacadeIT` (+2), `FlywayBaselineIT` (19 migrations).
- Neon loaded from the snapshots (`cloud,job` `filing-ingest`, default `source=snapshot`): V17-V19 applied, 110
  filings, 2,295 chunks, 0 model calls, 67 s, then `REINDEX`; `research_chunks` 22 MB (HNSW 9 MB), Neon 47 MB of
  0.5 GB. Filtered search with `ef_search` 100 + `iterative_scan = strict_order` filled the top 5 for JPM. A `.env`
  value with `&` breaks `source .env` in bash (the JDBC URL got cut): read it line by line instead.
- DESIGN updated (with your OK): section 8 rows for embedding model, chunking and dedup marked decided with ADR
  links; `FilingChunk` record as in the code; vector snapshot noted in 7.3.
- Verified: full `./mvnw verify` green, 476 unit + 163 IT + `JsonLoggingIT` (incl. `ArchitectureTest`); `JsonLoggingIT`
  needed the hashing embedder (own context). A stale `failsafe-summary-json-logging.xml` from a failed run fails
  `verify` even when the test passes: delete `target/failsafe-reports` (`clean` was blocked by a file lock).

**Decisions**
- [ADR 0027](decisions/0027-filing-chunking.md) C1 filing chunking (512 tokens, section-bounded, jtokkit, metadata
  header).
- [ADR 0028](decisions/0028-embedding-model.md) V1 embedding model (Ollama nomic-embed-text v1.5, `truncate: false`,
  ingest as metrics; local comparison in slice 4).
- [ADR 0029](decisions/0029-embeddings-without-ollama.md) V2 embeddings without Ollama (hashing fake in tests,
  query replay, committed vector snapshot).
- [ADR 0030](decisions/0030-vector-storage.md) V3 vector storage (own table, `vector(768)`, HNSW + iterative scan,
  cosine, text binding).
- [ADR 0031](decisions/0031-no-btree-index-on-embedding-model.md) no B-tree on `embedding_model` (partly supersedes
  0030).
- [ADR 0032](decisions/0032-news-dedup-stays-trigram.md) D1 revisit: trigram dedup stays (0 of 31 reworded
  duplicates caught, but no clean embedding threshold and no model in the scheduled job); same-event grouping moves
  to the M4 brief. Settles ADR 0009's provisional threshold.
- [ADR 0033](decisions/0033-neon-pgvector-086-no-routine-reindex.md) Neon runs pgvector 0.8.6, not 0.8.0: no
  routine `REINDEX` after a snapshot load, record the version instead (supersedes the Neon part of 0030).

**AI concepts introduced / explained**
- Tokens and token counting (jtokkit `cl100k_base` as an estimate, the model's own `prompt_eval_count`).
- Recursive chunking, overlap, contextual header; why the header is not stored.
- Embedding task prefixes (`search_document: `, `clustering: `); feature hashing as a test embedding.
- HNSW (graph, `m`, `ef_construction`, `ef_search`), post-filtering and iterative scan; why the planner may pick a
  B-tree and an exact sort instead.

**Open questions / blockers**
- Retrieval observation for slice 4: a filtered JPM search on Neon returned three near-identical table-of-contents
  chunks (one per 10-Q) in the top 3. TOC / boilerplate chunks and the same text across filings can crowd top-k.

---

## Session 18 — 2026-11-15 — M2 slice 2: filing source and ETL (no embeddings)

**Phase:** M2 / slice 2, on branch `feat/m2-research`
**Goal:** Fetch, extract, screen and store the SEC filings of the held stocks, with a committed text snapshot.

**Done**
- G1 / G2 decided (`3f45fe5`, ADR 0025, 0026); V17 `instruments.cik` (`ae83404`); research domain and ports
  (`91891a9`); V18 + JDBC repository (`a9f30af`); jsoup 1.24.1 approved (`6187383`).
- EDGAR adapter (`95a7c3e`): `RestClient`, `User-Agent` from `SEC_USER_AGENT`, 150 ms throttle, `RetryTemplate`,
  `HtmlText` (jsoup), EX-99.1 via `-index.htm`; real trimmed AAPL fixtures, WireMock tests.
- Extractor v2 (`8ba00ac`): running headers, page numbers, TOC links and footers dropped (MSFT 10-K Item 1A 5.9K ->
  81K characters); JPM / XOM MD&A pointer and XOM's new CIK accepted (ADR 0025 update).
- Snapshot (`7b39f0a`): `data/filings/{TICKER}/{accession}.json`, LF JSON, atomic write, content-hash check on read.
- Ingest (`921f73a`): `ResearchFacade.ingestFiling` / `ingestFilings` / `ingestHeld`; sections screened by
  `ComplianceFacade.screenUntrustedContent` (source `filing`); per-filing failures reported. Fixed on the way: V18
  `extractor_version` `VARCHAR(16)` too short for `html-1/sections-2` (edited in place, never merged).
- Job `filing-ingest` (`f797039`): own lock group, admin endpoint + runner, no cron, `FAILED` at half failed.
- First live ingest (`f2d29e6`, `54bb46c`): 9 companies, 110 filings (8 10-K, 18 10-Q, 84 8-K), 204 sections,
  3.97 M characters, 0 suspected, 0 failed; snapshot 3.9 MB / 110 files, tables 2.3 MB; about 2 min live, 9 s from
  the snapshot. Found: filing-agent 8-Ks write `Item&#8201;8.01` (thin space), 10 had no section -> `HtmlText` v2;
  provenance now updated when the hash is the same.
- Verified: full `./mvnw verify` green at slice end, 447 unit + 158 IT + `JsonLoggingIT` (incl. `ArchitectureTest`).
- Live spend: 0 USD (no LLM call; EDGAR is free).

**Decisions**
- [ADR 0025](decisions/0025-filing-corpus.md) G1 corpus, with the 2026-11-15 extraction update.
- [ADR 0026](decisions/0026-filing-source-snapshot-and-cik.md) G2 source, snapshot, CIK, with the 2026-11-15 first
  live ingest update (provenance update on an unchanged hash, `HtmlText` v2).
- Without an ADR (recorded in PLANNING): EX-99.1 via `-index.htm`; stale snapshot files kept, the selection policy
  filters (pruning with M6); ingest before the live run (order change); a failing filing is reported and the run goes
  on; job no deadline; V18 edited in place.

**AI concepts introduced / explained**
- Corpus design for RAG: which documents and sections to keep, and why boilerplate (TOC, page furniture) hurts
  retrieval before any embedding exists.
- Provenance per passage (accession, source URL, extractor version, content hash): the basis for citations and for
  re-ingest only when the text changed.
- Prompt-injection screening of retrieved documents at ingest (indirect injection): flag and keep out of retrieval
  instead of deleting.

**Domain questions added** (also in PLANNING)
- 2026-11-15: an unchanged filing keeps its screening, so a new injection pattern does not re-screen stored text.

**Open questions / blockers**
- Branch `feat/m2-research` is local only (17 commits ahead of `master`, not pushed).
- The footer rule could drop three same-label table rows with rising numbers; not seen in 110 filings.
- XOM has no 10-K under CIK 2115436 until about 2027-02; JPM / XOM Item 7 is a pointer (revisit with the RAG evals).
- Excluding suspected sections from retrieval had no task yet: added to slice 3 (not chunked, not embedded).

**Next session**
- M2 slice 3: chunking, embeddings, vector store; settle C1, V1, V2, V3 first -> ADRs; ask before the pgvector /
  tokenizer dependencies.

**Proposed commit message**
> docs: log session 18 (M2 slice 2 done: filing source, snapshot, ingest)

---

## Session 17 — 2026-11-14 — M2 slice 1: eval comparability, classification prompt v2

**Phase:** M2 / slice 1 (M1 carry-overs), on branch `feat/m2-research`
**Goal:** Make the eval gate compare only like with like, then ship and measure classification prompt v2.

**Done**
- Eval follow-up (2) (`617fc68`): `GoldenSetFingerprint` (cases + SHA-256 over the parsed cases, canonical form
  pinned by a Python-computed hash); gate verdicts `NOT_COMPARABLE` / `BASELINE_ACCEPTED`
  (`briefwise.news.eval.accept-new-baseline`, `evals.yml` dispatch input `accept_new_baseline`); model / prompt
  differences compared and named. `baseline.json` backfilled with `goldenSha256` (production code, no model call,
  after a byte check against a fresh decryption).
- P1 decided (`c926ec1`, ADR 0023): empty `affectedTickers` only for `LOW`; narrower `PRODUCT`; one `v2`.
- Prompt v2 (`d8324bc`): `system.md` v2 + synthetic gift-guide example (no golden leak), version + hash;
  `ClassificationAnswer` accepts `[]` only with `LOW`. Found on the way: `markAffected` with `[]` would have sent
  `IN ()` (invalid SQL); the adapter now skips it.
- Replay re-recorded (`bf708bd`, 0.0022 USD): 11 synthetic items (new item 11: passing mention -> `LOW`/`OTHER`/no
  ticker); v2 changed items 7 and 10, so the 3 summaries were re-recorded too (job runner, since admin runs skip
  `summarize`; README fixed). Cache: 2,343 tokens written once, read by the other 10.
- Eval v2 (`d19777c`, 0.0119 USD, local `job,eval`, throwaway DB): gate passed, sentiment macro F1 0.809 vs 0.785
  (+2.4 pp), event type 0.584 (+1.3), relevance 0.657 (-2.0), unusable 5 -> 1; adopted as `baseline.json`.
- Verified: `./mvnw verify` 367 unit + 148 IT + `JsonLoggingIT` green (incl. `ArchitectureTest`) after the last code
  change (`bf708bd`); later commits are eval results and docs only.
- Total live spend this session: about 0.014 USD.

**Decisions**
- [ADR 0022](decisions/0022-eval-baseline-comparability.md): only the golden set makes a baseline not comparable;
  content hash; one-off backfill; manual accept path that cannot hide a regression (amends ADR 0018).
- [ADR 0023](decisions/0023-classification-prompt-v2-scope.md): prompt v2 scope (P1).
- [ADR 0024](decisions/0024-classification-prompt-v2-eval-result.md): v2 measured and adopted as the baseline.
- Without an ADR: 11th synthetic replay item; summaries re-recorded with the job runner; DESIGN 10 gate wording.

**AI concepts introduced / explained**
- Eval comparability: the golden set is the ruler, model and prompt are what is measured; dataset fingerprinting
  (content hash over parsed cases, plaintext not ciphertext); a pinned canonical form as a contract.
- Structured-output limits: `minItems` only 0 or 1; forcing a non-empty list makes the model guess (a quiet
  hallucination), so the rule lives in code instead.
- Not tuning a prompt on the test set (overfitting the eval); synthetic few-shot examples only.
- Replay keys include the prompt version: a bump invalidates every recording, and labels feeding a second prompt
  (summaries) invalidate its recordings too.
- Reading small-class metrics: a 5 pp swing from one or two rows is noise; look at several metrics and the
  confusion matrix together.

**Domain questions added** (also in PLANNING)
- 2026-11-14: news listed under a related issuer's ticker (`KO` vs `COKE`).

**Open questions / blockers**
- Branch `feat/m2-research` is local only (5 commits, not pushed); `evals.yml` has not run with the new
  `accept_new_baseline` input yet.
- Prompt v3 candidates in the backlog: `PRODUCT` still 47 predicted for 14 true, relevance `HIGH` 34 for 18.
- Nit: `latest.md` shows "**Gate: PASSED** (PASSED)"; show the verdict only when it adds information.

**Next session**
- M2 slice 2: filing source and ETL; settle G1 (corpus) and G2 (source, snapshot, CIK mapping) first -> ADRs.

**Proposed commit message**
> docs: log session 17 (M2 slice 1 done: eval comparability, prompt v2)

---

## Session 16 — 2026-11-07 — M1 close-out: cost fixes, recordings, first eval, Neon, job hardening

**Phase:** M1 / close-out (steps 1–8 agreed at session start; M1 is complete except the post-merge items)
**Goal:** Finish and run M1: fix what the walkthroughs found, make the first paid runs (recordings, eval, Neon) and
prepare the merge of `feat/m1-news-pipeline`.

**Done**
- Step 1, pricing escape (`17d2ea1`): LLM calls are priced by the configured model; the echoed model ID goes to
  `ai_generation_log.response_model` (V16); `AiopsFacade.ensureConfigured` in every adapter constructor (missing
  price/budget stops startup); recording after a paid call logs instead of throwing.
- Step 2, evals (`f974fa9`): a batch past `max-wait` is cancelled and its billed results recorded (`cancel-wait` 5m);
  `evals.yml` runs only on the classification prompt, the encrypted golden set and `evals/scripts/**`; DESIGN 13.4 /
  14.2 updated.
- Step 3, recordings (`e729f19`, 0.0020 USD, throwaway DB): `evals/replay/news-classification.jsonl` (10) and
  `news-summary.jsonl` (3); `classification-recorded.json` (+1 IT); prompt cache confirmed (2,058 tokens written once,
  read by the other 9). Anthropic echoes `claude-haiku-5-5`. Fixed on the way: `fixtures-dir` broke `local`/`demo`
  startup (bound as `String` now); the export missed summaries; the recording procedure uses a throwaway database
  (the dev DB holds 1,908 real `RECEIVED` items the sweep would have sent to the model).
- Step 4, eval (`527f7b2`, 0.0118 USD): golden set encrypted (round trip checked), secret `EVAL_DATA_PASSPHRASE`;
  first run on Haiku 5.5, prompt v1: sentiment macro F1 0.785 (random 0.853), relevance 0.676, event type 0.572,
  5/258 unusable (empty `affectedTickers`); committed as `baseline.json`; `*.gpg binary`.
- Step 5, jobs (`3c33fb0`): provider-error window 96h; sweep `FAILED` at >= half failed, `SKIPPED` on deferral,
  `TIMED_OUT` at the deadline; sweep and summaries take the run deadline; `JobLock` / `PostgresJobLock` (advisory lock,
  news jobs share `news-pipeline`); `NewsSweepIT`, `PostgresJobLockIT`; DESIGN 7.1 wording.
- Step 6, Neon: EU (Frankfurt) project, Postgres 16, direct endpoint; 16 migrations, price snapshot (45,180 rows)
  loaded; GitHub secrets set (`NEON_*`, `ANTHROPIC_API_KEY`, `FINNHUB_API_KEY`). First `cloud,job` `news-ingest`
  against Neon (backfill, max-duration 40m): 825 inserted, 801 classified, 24 unusable (2.9%), 3 summaries,
  0.080 USD, 33 min, exit 0. `.env` `NEON_JDBC_URL` converted to JDBC form.
- Step 7 (`62268c7`): a summary draft rejected by compliance and replaced by the template is flagged in the generation
  log (`GenerationAudit` -> `AiopsFacade.markFallback`, replay key cleared); `generatedAt` = selection time; admin runs
  skip `summarize`; UI budget notice from `SKIPPED` steps (429 branch kept).
- Step 8: open M1 items moved to M2 (prompt v2, baseline comparability), M4 (summary ids, jobs minor), M6 (demo
  Compose profile, required eval check).
- Verified: `./mvnw verify` 347 unit + 145 IT green (incl. `ArchitectureTest`); UI lint, typecheck, 41 Vitest tests.
- Total live spend this session: about 0.094 USD.

**Decisions**
- [ADR 0019](decisions/0019-price-by-configured-model-and-startup-check.md): price by configured model, audit the echoed
  ID, startup check, never throw after a paid call.
- [ADR 0020](decisions/0020-classification-model-from-first-eval.md): Haiku 5.5 kept for classification (L2); first
  run is the baseline.
- [ADR 0021](decisions/0021-job-run-limits-status-and-lock.md): 96h window, threshold sweep status, run deadline for
  sweep and summaries, advisory lock (amends ADR 0016).
- Without an ADR (small, recorded in PLANNING / DESIGN): narrower `evals.yml` trigger; recorded body as an extra
  fixture instead of replacing the hand-written one; summary fallback flag in the log; `generatedAt` at selection;
  admin runs skip summaries; UI budget notice from step statuses plus the 429 branch; backfill run with a 40m
  `max-duration`.

**AI concepts introduced / explained**
- Model alias vs dated snapshot: price and budget by what we chose to call, keep the served ID for audit and evals.
- Batch billing: finished requests are billed even when the batch is cancelled; record them or the budget under-counts.
- Prompt caching economics: one cache write (1.25x), then reads at 0.1x; works because the stable prefix comes first.
- Macro F1 vs accuracy on an imbalanced golden set; reading a confusion matrix (errors towards `NEUTRAL`, `HIGH` and
  `PRODUCT` over-predicted); label bias from Claude-drafted labels.
- Postgres advisory locks: a session-scoped lock on a chosen key, released when the session ends.

**Domain questions added**
- None new; three 2026-11-07 questions decided (ADR 0021) and the admin-drain question decided (admin runs skip
  summaries).

**Open questions / blockers**
- After merge (you): first `workflow_dispatch` of `morning-pipeline` on `master`, then `PIPELINE_ENABLED=true`; watch
  `failed` / `gaveUp` / `stoppedOnDeadline` in the first scheduled runs.
- One Kafka consumer classifies about 1.9 s per item: a heavy news day (> ~450 items) will hit the 15m
  `max-duration`; leftovers go to the next run. Consumer concurrency is a candidate if it happens often.
- Live unusable rate 2.9% vs 1.9% in the eval (empty `affectedTickers`): prompt v2 in M2.

**Next session**
- Merge `feat/m1-news-pipeline` (after CI), the first GitHub pipeline run, then split M2 into slices.

**Proposed commit message**
> docs: close out M1 (progress log, move open items to M2/M4/M6)

---

## Session 15 — 2026-11-01 — M1 slices 9 and 10: UI News, Portfolio v0, Dashboard v0

**Phase:** M1 / slices 9 and 10 (the last M1 slices; built 2026-10-28, verified and logged today)
**Goal:** Show the news pipeline in the UI: a news feed with AI labels and "run now", a portfolio page with daily move
and the daily AI summary, and a dashboard of portfolio tiles.

**Done**
- `news`: `GET /api/news` (newest `RECEIVED` / `CLASSIFIED` / `UNCLASSIFIED` items, optional `portfolioId`, `limit`
  1..200) because the per-portfolio `relevant` list never contains `UNCLASSIFIED` items: `NewsFeedItem`, port
  `NewsFeed`, `NewsFeedService`, `NewsRepository.findFeed` (JDBC), `NewsFacade.getNewsFeed`, `NewsController`.
- `portfolio`: `GET /api/portfolios/{id}/daily-move` (weight x daily change per priced position, summed; unpriced
  positions listed with the covered weight): `PortfolioDailyMove`, `InstrumentMove`, port `InstrumentMoves` +
  `FacadeInstrumentMoves` (calls `MarketFacade`), `PortfolioFacade.getDailyMove`.
- Summary `model` / `promptVersion` nullable in the OpenAPI spec; `docs/openapi.json` + `ui/src/api/schema.d.ts`
  regenerated; `docs/api.http` (feed 200/404/400, daily move 200/404); DESIGN 6.2 facade table.
- UI: react-router 8.5.1 (declarative mode) with nav in `AppShell`; `AiMarker` (all ADR 0007 states); News page
  (sentiment icon + label, relevance, event type, expandable rationale, `UNCLASSIFIED` with reason, `RECEIVED`,
  headline + `safeHref` link, portfolio filter in the URL, "Run news now" with step list, SKIPPED and 429 states);
  Portfolio v0 (positions, daily move, AI summary with numbered sources, disclaimer, violations, template / empty /
  no-summary states); Dashboard v0 (daily move, relevant news count).
- Tests: `NewsFeedItemTest`, `NewsFeedServiceTest`, `PortfolioDailyMoveTest`, `PortfolioQueryServiceTest` (+2),
  `NewsRepositoryAdapterIT` (+2), `NewsControllerIT`, `PortfolioControllerIT` (+3); Vitest for `AiMarker`, `links`,
  `news`, `format`, the API client and the News / Portfolio / Dashboard / Status pages (10 files, 39 tests).
- Verified today: `./mvnw verify` 331 unit + 135 IT green (incl. `ArchitectureTest`); UI lint, typecheck, API types up to date, 39 Vitest tests, build
  green.
- DESIGN 10: "Domain expert in the loop" (who defines labels, error costs, acceptance criteria and the M4 brief
  rubric; the maintainer as stand-in; label bias and the human review required by ADR 0010); M5 backlog item to
  state it in MODEL_CARD and README.
- Walkthrough for the owner: milestones and where AI sits, profiles (`replay` is a provider, not a profile;
  `cloud,job` in GitHub Actions is the "production" run), backend reading path through the M1 use cases.

**Decisions**
- react-router 8.5.1 instead of the 8.4.0 named in ADR 0007 (current release; ADR 0007 amended in place).
- Feed endpoint added beside `relevant` (the plan assumed the UI could reuse `relevant`).

**AI concepts introduced / explained**
- The AI marker (transparency, EU AI Act Art. 50): every model-written text shows its review state (draft, template
  fallback, approved, rejected), model and prompt version and a link to its sources, so a reader can tell generated
  from computed content and trace it.
- Evals as the test oracle for probabilistic output; label bias from model-drafted labels and the role of a domain
  expert (BA / RM) in labelling and acceptance criteria.

**Domain questions added**
- None (the daily move uses stored weights, already covered by the 2026-10-16 stale-weight question).

**Open questions / blockers**
- Still yours: recording runs (`news-classification`, `news-summary`), encrypt + commit the golden set
  (`EVAL_DATA_PASSPHRASE`), first live eval + `baseline.json`, Neon project + secrets. Then the L2 ADR.
- Gaps found in the review: DESIGN 12 asked for circuit breaker + time limiter while ADR 0005/0012 chose retry only:
  resolved by aligning DESIGN 8, 12, 16 and CLAUDE.md with the ADRs (your decision; no new ADR, the ADRs already
  record it). No metrics beyond health, no latency measurement, no coverage / static analysis / security scans in
  CI: kept for the Production-readiness review (PLANNING backlog), nothing pulled earlier.
- The demo shows no news (no Finnhub key, no fixtures yet; 2026-10-27 question).

**Next session**
- Close the remaining M1 items with you and merge
  `feat/m1-news-pipeline`; split M2 into slices.

**Proposed commit message**
> feat(ui): news feed, portfolio v0 and dashboard v0 over new feed and daily-move endpoints

---

## Session 14 — 2026-10-28 — M1 slice 8: classification eval

**Phase:** M1 / slice 8
**Goal:** Measure news classification against the golden set (macro F1, confusion matrix, cost per 1,000) through the
Message Batches API, with a regression gate in CI, without publishing the licensed headlines.

**Done**
- Data: 14 golden `ANALYST` relabels accepted (14/14); `build_golden.py` (258 golden rows, 2 summaries repaired from
  UTF-8-as-Latin-1 mojibake, label and few-shot leakage checks); `encrypt-golden.sh` / `decrypt-golden.sh` (gpg
  AES-256, round trip tested); export command fixed for UTF-8; clear CSV git-ignored.
- `news` domain: `GoldenCase`, `EvalLabels`, `EvalPrediction`, `ConfusionMatrix` (with an invalid column),
  `ClassMetrics`, `LabelScores` (macro F1, accuracy, "too few" below 10), `EvalScores`, `EvalReport` (all + random
  rows, invalid rate, cost per 1,000), `EvalBaseline`, `RegressionGate`, `BatchOutcome`, `EvalRun`.
- Ports `GoldenSet`, `BatchClassifier`, `EvalReports`, `ClassificationEvals`; `ClassificationEvalService`;
  `NewsFacade.evaluateClassification`.
- `AnthropicBatchClassifier`: one Message Batch with the production system prompt (cache marker), rendered data
  block, model, max tokens and the `OutputConfig` Spring AI builds from the same schema; leakage and worst-case
  budget pre-flight; polling; every result logged and counted at the batch price. `NoBatchClassifier`,
  `EvalBatchConfig` (SDK client via `AnthropicSetup`). `CsvGoldenSet` (RFC 4180), `FileEvalReports` + `EvalMarkdown`.
- `aiops`: `PricingTier` (shared kernel), `ModelPrice.costOf(tokens, tier)` (batch = half), tier overloads on
  `recordGeneration` / `checkAndRecordUsage`, `AiopsFacade.costOf`; budget `news-classification-eval` 0.50 USD/day.
- `jobs`: `news-classification-eval` (step `evaluate`, FAILED unless `PASSED`); `application-eval.yml`;
  `docs/api.http`; `.github/workflows/evals.yml`; `evals/results/news-classification/README.md`; skill
  `new-eval-case`; DESIGN 10, 13, 14, 16, 17 and CLAUDE.md skills updated.
- Smoke run of the jar (`job,eval`, real golden set, Anthropic URL pointed at a closed port): 258 cases loaded,
  worst-case estimate 0.085 USD, step FAILED, exit 1 as designed; nothing sent.
- Tests: `LabelScoresTest`, `RegressionGateTest`, `EvalReportTest`, `ModelPriceTest` (+1),
  `ClassificationEvalServiceTest`, `CsvGoldenSetTest`, `FileEvalReportsTest`, `JobServiceTest` (+3),
  `AnthropicBatchClassifierIT`, `NewsEvalFacadeIT`. `./mvnw verify`: 319 unit + 126 IT green (incl.
  `ArchitectureTest`).

**Decisions** ([ADR 0018](decisions/0018-classification-eval.md))
- E1: all three labels reported (all + random rows), only sentiment macro F1 gated, -3 pp vs `baseline.json`.
- E2: Java runner reusing the production prompt and schema; batches through the Anthropic SDK.
- Golden set committed only gpg-encrypted (resolves the 2026-10-21 licence question); results hold metrics only.
- First run: Haiku 5.5 as is; Sonnet, few-shot ablation and Alpha Vantage to the backlog.
- Not in the plan: `anthropic-java-core` stays transitive. Declaring it made Maven pick the SDK's victools 4.38.0
  over Spring AI's 5.0.0 and broke Spring AI's schema generator.

**AI concepts introduced / explained**
- What an eval harness does; golden set labelled before model output; label bias from Claude-drafted labels.
- Accuracy vs macro F1 on imbalanced classes (an all-NEUTRAL model: 78% accuracy, macro F1 ~0.29); confusion matrix.
- Few-shot leakage; Message Batches (half price, asynchronous, cache hits best effort); relative regression gate
  and run-to-run noise.

**Domain questions added**
- None.

**Open questions / blockers**
- You: passphrase + secret `EVAL_DATA_PASSPHRASE`, encrypt and commit the `.gpg`; `ANTHROPIC_API_KEY` secret (also
  slice 6); first live run (~0.02 USD), commit its `latest.json` as `baseline.json`; then the L2 ADR.
- With 19 NEGATIVE rows, run-to-run noise is close to the 3 pp gate; revisit after a few runs.
- Recording runs (slices 5 and 7) and the Neon setup are still open.

**Next session**
- After your first eval run: L2 ADR from its numbers. Then M1 slice 9 (UI: News).

**Proposed commit message**
> feat(news): classification eval over an encrypted golden set via the Message Batches API, with a regression gate in evals.yml

---

## Session 13 — 2026-10-28 — M1 slice 7: daily portfolio summary

**Phase:** M1 / slice 7
**Goal:** A short, cited daily news summary per portfolio, made in the pipeline behind a regeneration gate and a
compliance check, with a template fallback; read through a GET.

**Done**
- `compliance`: `TextRules.M1` (advice-phrasing patterns for `NO_RECOMMENDATION` / `NO_FORECAST`,
  `CITATION_REQUIRED`, `DISCLAIMER_REQUIRED`), `Disclaimer`, `TextCheckService`; `ComplianceFacade.checkText`,
  `disclaimer()`.
- Flyway V15: `news_portfolio_summaries` (one row per portfolio and UTC date, upserted; points and violations JSONB)
  plus selection indexes. `FlywayBaselineIT` 14 -> 15.
- `news` selection: `ClassifiedNews`, `RelevantNews`, `SelectionPolicy` (HIGH+MEDIUM, 24 h, relevance then held
  weight, cap 15), `RelevantNewsService`, `NewsRepository.findClassified` (JDBC), `FacadePortfolioHoldings`;
  `NewsFacade.getRelevantNews`.
- `news` summary: `RegenerationGate`, `SummaryComposer` (citations from ids, template), `PortfolioSummaryService`
  (gate -> LLM -> check -> one re-ask with corrections -> template fallback; loop stops at the first deferral),
  `SummaryRepositoryAdapter`; `NewsFacade.summarizeForPortfolio`, `summarizePortfolios`, `getLatestSummary`.
- LLM adapter by the `llm-adapter` skill: `prompts/news-summary/` v1, `SummaryAnswer`, `LlmNewsSummarizer`,
  `NoChatModelNewsSummarizer`, `NewsSummaryConfig`/`Properties`; classifier options bean now `@Qualifier`ed.
- `jobs`: `summarize` step after the sweep in `news-ingest` (SKIPPED on timeout or deferral).
- `GET /api/portfolios/{id}/news/relevant`, `/news/summary` (`PortfolioNewsController`); `docs/api.http`;
  `docs/openapi.json` + `ui/src/api/schema.d.ts` regenerated; `evals/replay/README.md` summary recording step;
  DESIGN 6.2, 6.3, 7.1, 13.7.
- Tests: `TextRulesTest`, `SelectionPolicyTest`, `RegenerationGateTest`, `SummaryComposerTest`,
  `RelevantNewsServiceTest`, `PortfolioSummaryServiceTest`, `NewsSummaryPromptTest`, `SummaryAnswerTest`,
  `JobServiceTest` (+2); `LlmNewsSummarizerIT`, `ReplayNewsSummaryIT`, `SummaryRepositoryAdapterIT`,
  `NewsSummaryFacadeIT`, `PortfolioNewsControllerIT`, `NewsRepositoryAdapterIT` (+2), `ComplianceFacadeIT` (+2),
  `JobsFacadeIT`; `RecordingNewsSummarizer` in the shared IT context. `./mvnw verify`: 286 unit + 119 IT green
  (incl. `ArchitectureTest`); UI lint, typecheck, tests green.

**Decisions** ([ADR 0017](decisions/0017-daily-portfolio-summary.md))
- Haiku 5.5, feature `news-summary`, effort `low`, `max-tokens` 2048, 0.05 USD/day; no few-shot (prefix below the
  cache minimum).
- Pipeline step + read-only GET; deterministic advice-phrasing rules, one re-ask, template fallback; fixed
  disclaimer appended in code.
- Selection HIGH+MEDIUM / 24 h / relevance then weight / 15; gate: none today, today's template or empty, or a new
  HIGH item. Stale `RECEIVED` items fall outside the window.

**AI concepts introduced / explained**
- Grounded summarisation (only the supplied items) and citation by id, validated in code.
- Deterministic guardrails vs an LLM judge; re-ask with feedback (self-correction) bounded to one try.
- The regeneration gate as cost control; graceful degradation to a template marked `isFallback`.
- Why the disclaimer is appended in code, not generated.

**Domain questions added** (also in PLANNING)
- Faithfulness / number grounding of summary points before M4?
- Template quotes headlines that can trip the rules.
- Summary per portfolio vs per client.

**Open questions / blockers**
- Recording runs for `news-classification` and `news-summary` (yours) and the Neon setup are still open.
- Summary `model` / `promptVersion` are nullable but typed `string` in the generated TS (slice 10).

**Next session**
- M1 slice 8: classification eval (decide E1, E2 first).

**Proposed commit message**
> feat(news): daily portfolio news summary with selection, regeneration gate, compliance check and template fallback

---

## Session 12 — 2026-10-28 — M1 slice 6: inbound adapters, sweep and daily pipeline

**Phase:** M1 / slice 6
**Goal:** Trigger the news pipeline from an admin endpoint, the in-app scheduler and a job runner for GitHub Actions,
and pick up items stuck in `RECEIVED` with a sweep.

**Done**
- Checked the kafka-clients 4.2.1 `Admin` API (`describeTopics`, `listConsumerGroupOffsets`, `listOffsets`) in the jar.
- Flyway V14: `news_items.sweep_attempts`, reason `RETRIES_EXHAUSTED`, partial indexes for the sweep and for reopening
  provider errors. `FlywayBaselineIT` 13 -> 14.
- `news`: `SweepPolicy`, `SweepSummary`, ports `PendingClassification` (inbound) and `NewsConsumerLag` (outbound);
  `NewsSweepService` (reopen recent `PROVIDER_ERROR` -> pick old `RECEIVED` without a pending outbox row -> count the
  attempt -> give up above the cap or `process`; stop at the first deferral); `KafkaNewsConsumerLag`;
  `NewsFacade.classifyPending`, `consumerLag`; `briefwise.news.sweep.*`. Stopgap `NewsStartupIngest` removed.
- New `jobs` context: `JobName`, `JobRun`/`JobStep`/`JobStatus`/`JobTrigger`, `RunPolicy`; `JobService` (ingest ->
  publish until nothing pending -> drain (runner only) -> sweep; failing steps recorded, budget -> `SKIPPED`, timeout
  skips the sweep); `JobsFacade.run`; `FacadeNewsPipeline`; `AdminJobController`
  (`POST /api/admin/jobs/{job}/run`); `SchedulingConfig` (`mode=scheduled` + `enabled`); `JobLauncher` (enabled flag,
  correlation ID per run); `JobRunner` (`--briefwise.job`, exit 0/1/2 via `ExitCodeGenerator`, `BriefwiseApplication`
  exits). `briefwise.job-runner.*`; relay scheduler off in `job`.
- `.github/workflows/morning-pipeline.yml` (cron `30 4 * * 1-5` + dispatch, `PIPELINE_ENABLED`, Kafka service,
  `cloud,job`, Neon secrets). `docs/api.http` jobs section; `docs/openapi.json` + `ui/src/api/schema.d.ts`
  regenerated; labelling README uses the admin endpoint; DESIGN 6.2, 7.1, 13.2, 14.2 updated.
- Tests: `NewsSweepServiceTest`, `JobServiceTest`, `JobModelTest`, `JobRunnerTest`, `JobLauncherTest`, `PoliciesTest`
  (+1); `NewsRepositoryAdapterIT` (+3 sweep queries), `NewsKafkaIT` (+lag reaches 0, DLT'd item swept),
  `JobsFacadeIT` (runner end to end over Kafka), `AdminJobControllerIT` (200/404/400). `./mvnw verify`: 222 unit +
  91 IT green; UI lint, typecheck, tests green.

**Decisions** ([ADR 0016](decisions/0016-jobs-sweep-and-job-runner.md))
- Sweep = `classifyPending` (min-age 10m, batch 200, cap 3 -> `RETRIES_EXHAUSTED`, stop at first deferral);
  `PROVIDER_ERROR` retried within 48h; done = Kafka consumer lag 0; timeout exits 1; admin endpoint open until M4;
  Neon secrets as in `application-cloud.yml`.
- `JobsFacade` added (the plan said "only if needed"): controllers in this codebase call their own context's facade.

**AI concepts introduced / explained**
- Consumer lag (end offset minus committed offset) as the "done" signal of a batch job on a short-lived broker.
- Reconciliation sweep vs DLT replay: Postgres as the source of truth repairs whatever the message path lost.
- Retry caps against poison items; stopping on a deferral because the LLM budget is per feature and day.
- Exit codes as the contract between a job and CI (GitHub emails on a non-zero exit).

**Domain questions added** (also in PLANNING)
- Does counting budget deferrals as sweep attempts risk giving up on healthy items?
- Should stale `RECEIVED` items still be classified?

**Open questions / blockers**
- Neon project and GitHub Secrets/variable are yours; then run `cloud,job` locally once and dispatch the workflow
  after the branch is merged (`workflow_dispatch` needs the file on `master`).
- The slice 5 recording run is still open.
- The workflow has not run yet; first run may need fixes (Neon JDBC URL with `sslmode=require`).

**Next session**
- Neon setup + first pipeline run (yours), then M1 slice 7: daily portfolio summary (decide S1 first).

**Proposed commit message**
> feat(jobs): run the news pipeline from an admin endpoint, scheduler and job runner, and sweep stuck items

---

## Session 11 — 2026-10-27 — M1 slice 5: replay provider

**Phase:** M1 / slice 5
**Goal:** Answer LLM calls from recordings in CI and the demo (zero cost, deterministic), and write the `llm-adapter`
skill.

**Done**
- Checked the Spring AI 2.0.2 sources: `CallAdvisor`/`CallAdvisorChain`, `ChatClientRequest`/`Response` records with a
  context map, `ChatModelCallAdvisor` at `LOWEST_PRECEDENCE`, advisor params accumulate across `.advisors(...)` calls.
- `aiops` domain: `ReplayKey` (L7 normalisation + SHA-256), `ReplayEntry`, `ReplayPolicy`, ports `ReplayStore`
  (outbound) and `Replays` (inbound); `NewGeneration.replayKey` only for usable answers. `ReplayService` asks the
  stores in order.
- Stores: `ReplayFixtureStore` (`evals/replay/*.jsonl` at startup; a duplicate key or malformed line fails startup)
  before `AiopsRepositoryAdapter` (newest `ai_generation_log` row per key). Flyway V13 `replay_key` + partial index.
- `ReplayAdvisor` (package-private, just before the model call): pass through / hit with a `briefwise.replayed`
  marker / `ReplayMissException` / fallback. `LlmProperties` (`briefwise.llm.*`).
- `AiopsFacade`: `findReplay`, `replay(ReplayRequest)` (advisor + key params), `isReplayed`;
  `GenerationEntry.replay` carries the same request so record and lookup hash the same parts.
- `LlmNewsClassifier`: replay advisor on every call. Replayed answers are parsed but not logged, billed or re-asked;
  a miss -> `Deferred("no replay entry")`.
- Profiles: `test` and `demo` replay with `fail`. Demo: Anthropic with a dummy key and the discard port (no
  `spring.ai.model.chat: none` any more).
- `evals/replay/`: `synthetic_news.sql` (10 hand-written items, each sentiment, 9 event types, one multi-ticker),
  `export_replay.sql`, README with the recording procedure (WireMock proxy-record, cache check, header scrub).
- Tests: `ReplayKeyTest`, `ReplayServiceTest`, `ReplayAdvisorTest`, `ReplayFixtureStoreTest`,
  `NewGenerationTest`, `AiopsFacadeIT` (+2), `LlmNewsClassifierIT` (now `on-miss: fallback`, replay-key
  assertions, record-then-replay), new `ReplayNewsClassificationIT` (hit with zero HTTP requests, miss defers,
  other model misses). `FlywayBaselineIT` 12 -> 13 migrations. `./mvnw verify`: 187 unit + 82 IT green.
- Skill `llm-adapter`; DESIGN 6.2 (aiops facade methods) and 13.3 (advisor) updated.

**Decisions** ([ADR 0015](decisions/0015-replay-provider.md))
- Mechanism: `ChatClient` advisor instead of the `ChatModel` decorator in DESIGN; L7 light normalisation, call options
  not in the key; replay hits not logged; recordings from one live Haiku run on synthetic items.

**AI concepts introduced / explained**
- Record/playback (VCR pattern): determinism and zero cost vs fidelity. Replay proves wiring, the eval proves
  quality.
- Cache keys and normalisation: false hits (too loose) vs misses (too strict); why the prompt version stands for the
  system prompt.
- Advisors as middleware in the `ChatClient` chain: ordering, short-circuiting before the model call.
- Why a replayed answer must not be logged or billed (cost and audit stay truthful).

**Domain questions added** (also in PLANNING)
- How and where to seed the demo with synthetic news + matching fixtures.

**Open questions / blockers**
- Recording run not done: needs your `ANTHROPIC_API_KEY` (< 0.01 USD), steps in `evals/replay/README.md`. Until then
  `evals/replay/` has no `*.jsonl` and `classification-valid.json` stays hand-written.
- Maven wrapper from Git Bash cannot download Maven (Avast TLS): run `mvnw.cmd` from PowerShell with the user-level
  `JAVA_HOME` / `JAVA_TOOL_OPTIONS`.

**Next session**
- Recording run (your call), then M1 slice 6: jobs context, job runner, morning pipeline workflow, sweep,
  `classifyPending`.

**Proposed commit message**
> feat(aiops): replay LLM answers from recordings via a ChatClient advisor in test and demo profiles

---

## Session 10 — 2026-10-24 — M1 slice 4: classification, first LLM adapter by hand

**Phase:** M1 / slice 4
**Goal:** Replace the placeholder classifier with a real LLM adapter: code gate, injection screening, native
structured output, generation log with cache tokens, budget, fallback; tested only against WireMock.

**Done**
- Verified in docs and sources (2026-10-24): Spring AI 2.0.2 is the latest GA (on the official `anthropic-java`
  SDK 2.72.0); Haiku 5.5 supports structured outputs, takes no `temperature`, uses adaptive thinking with `effort`;
  512-token minimum cacheable prefix, 5 min / 1 h TTL.
- Dependencies (approved): `spring-ai-bom` 2.0.2, `spring-ai-starter-model-anthropic`, `spring-ai-starter-model-ollama`.
  One chat model per profile via `spring.ai.model.chat` (local `ollama`, cloud/job `anthropic`, test `anthropic` on
  WireMock, demo `none`).
- `prompts/news-classification/`: `system.md` (instructions, label definitions, 4 synthetic few-shot examples),
  `user.md` (`<news_item>` data block), `prompt.properties` (`version=v1` + SHA-256; a test fails on an unbumped
  change). On the classpath via a pom resource.
- `LlmNewsClassifier`: budget gate per attempt, native structured output (schema from `BeanOutputConverter` passed
  through the `ChatClient` context, response parsed by us), case-insensitive enums, one re-ask on invalid output,
  provider error -> fallback at once, every attempt to `ai_generation_log` + `checkAndRecordUsage`. Effort `low`,
  `maxTokens` 1024, SDK timeout 20 s / 1 retry, `SYSTEM_ONLY` caching. `NoChatModelNewsClassifier` defers when no
  model is configured.
- `NewsProcessingService`: gate (still `RECEIVED`, a ticker still held, else `SKIPPED`), screening ->
  `UNCLASSIFIED` `INJECTION_SUSPECTED`, classifier -> `CLASSIFIED` / `UNCLASSIFIED` (reason) / stays `RECEIVED`
  (deferred); conditional writes; in-process `NewsClassified` event. `EventType.ANALYST`.
- `compliance`: `screenUntrustedContent` with an M1 pattern list (`InjectionRules`), `InjectionSuspected` event.
- `aiops`: `TokenCount` with cache-write/read tokens, `ModelPrice` cache prices (configured or 1.25x / 0.1x),
  `GenerationEntry.subjectId`.
- Flyway V11 (`ai_generation_log` cache tokens + `subject_id` index), V12 (`news_items` label columns + reason,
  CHECKs; `news_item_tickers.affected`). `transitionFromReceived(to)` narrowed to `skipFromReceived`.
- Local CSV: 22 rows relabelled `OTHER` -> `ANALYST` (14 golden, 8 few-shot), listed in `evals/labelling/README.md`.
- Tests: `InjectionRulesTest`, `ContentScreeningServiceTest`, `NewsProcessingServiceTest` (rewritten),
  `NewsClassificationPromptTest`, `ClassificationAnswerTest` (incl. schema), `LlmNewsClassifierIT` (request shape,
  valid, malformed -> re-ask, malformed twice, unknown ticker, timeout, 529, budget); repository, facade and aiops
  ITs extended. `./mvnw verify`: 167 unit + 76 IT green.

**Decisions** ([ADR 0012](decisions/0012-news-classification-llm-call.md),
[0013](decisions/0013-untrusted-content-screening-m1.md), [0014](decisions/0014-classification-output-shape.md))
- L1 native structured output, own parsing; L2 Haiku 5.5 / `llama3.1:8b`; L3 4 synthetic examples in the system
  prompt; L4 effort `low` + `maxTokens` 1024 (no temperature); L5 `SYSTEM_ONLY` 5 min; L6 pattern list, no LLM call
  on a match; R1 keep ADR 0005, no circuit breaker.
- Relevance per holder of the ticker, output per item, `ANALYST` added (contracts -> `PRODUCT`), `subject_id` on the
  generation log.
- Deviation from PLANNING (approved): the consumer keeps calling `processIngested`; `classifyPending` moves to slice 6.

**AI concepts introduced / explained**
- Structured output: schema in the prompt vs native (constrained decoding: the API only lets the model produce
  tokens that fit the schema) vs forced tool call; why we parse ourselves (malformed attempts are logged and billed).
- Adaptive thinking and `effort` instead of temperature; thinking tokens count toward `max_tokens` and are billed as
  output.
- Prompt caching: stable prefix first, minimum length, TTL, write premium vs read discount, verified via
  `cache_read_input_tokens`.
- Few-shot examples and eval leakage (never from the golden set); synthetic examples because of the data licence.
- Indirect prompt injection: delimited data blocks, pattern screening, small blast radius without tools.
- Prompt versioning: version + content hash so results of different prompts never mix.

**Domain questions added** (also in PLANNING)
- A provider outage turns items `UNCLASSIFIED` (`PROVIDER_ERROR`) for good: should the slice 6 sweep retry them?

**Open questions / blockers**
- WireMock fixtures are hand-written to the documented format; no live call has been made. A one-off smoke call
  (about 0.0002 USD, needs `ANTHROPIC_API_KEY`) would confirm caching and the real response; your call.
- DESIGN updated (approved): 7.1 and 8 effort instead of "temperature 0", 6.3 `EventType` +`ANALYST`, 6.4 `InjectionSuspected` +`rules`.
- Ollama dev path untested (`llama3.1:8b` must be pulled; native structured output is model-specific).

**Next session**
- M1 slice 5: decide L7 (replay key normalisation), replay `ChatModel` decorator, `AiopsFacade.findReplay`, fixtures.

**Proposed commit message**
> feat(news): classify news with Claude Haiku via native structured output, injection screening and generation log

---

## Session 9 — 2026-10-24 — M1 slice 3: outbox and Kafka

**Phase:** M1 / slice 3 (no LLM calls)
**Goal:** Send stored news to Kafka `news.raw` through a transactional outbox and consume it idempotently, with
retries and a dead-letter topic.

**Done**
- Dependencies (approved): `spring-boot-starter-kafka` (Spring Kafka 4.1.1, kafka-clients 4.2.1) and
  `testcontainers-kafka` 2.0.5, versions managed by Boot 4.1.1 (checked in the Boot BOM). Awaitility 4.3.0 was
  already on the test classpath through `spring-boot-starter-test`.
- Flyway V10 `news_outbox` (id = message id, key, JSONB payload, correlation ID, attempts, last error,
  `published_at`, partial index on pending rows).
- `NewsIngestService` stores a `RECEIVED` item and its `NewsIngested` outbox row in one transaction; near-duplicates
  get no row. `NewsOutboxAdapter` (JDBC) enforces the caller's transaction (`MANDATORY`).
- `OutboxRelayService`: batches of 100 per transaction, `FOR UPDATE SKIP LOCKED`, mark published after the
  broker ack, stop at the first failed send. `NewsFacade.publishPending()`; `OutboxRelayScheduler` every 5 s
  (`briefwise.news.outbox.relay-enabled`, off in `test`). Producer `acks=all` and fail-fast timeouts
  (`max.block.ms` 5 s, delivery 10 s).
- `NewsRawListener` -> `NewsFacade.processIngested` -> `NewsProcessingService` (status gate + conditional
  `UPDATE ... WHERE status = 'RECEIVED'`). Own listener container factory with `DefaultErrorHandler`: 3 attempts
  1 s apart, then `news.raw.DLT` (same partition); malformed messages and unknown items go there without retries.
  Correlation ID travels as the `X-Correlation-ID` header into the consumer's MDC.
- `PlaceholderNewsClassifier` (never classifies, items stay `RECEIVED`) until slice 4; `NewsRepository.findById`
  with a MapStruct mapper.
- Tests: `OutboxRelayServiceTest`, `NewsProcessingServiceTest`, `NewsRawMessagesTest`, `NewsOutboxAdapterIT`
  (transaction required, order, `SKIP LOCKED`), `NewsKafkaIT` (relay -> consumed, duplicate -> one classification,
  failing -> 3 attempts -> DLT, malformed / unknown -> DLT), repository and facade ITs extended. Kafka container
  in `TestcontainersConfig`; `RecordingNewsClassifier` keeps one shared Spring context. `./mvnw verify`: 131 unit +
  63 IT green.
- Flaky `FinnhubNewsSourceTest` (300 ms read timeout vs cold WireMock, failed 1 in 3 runs): timeout 1 s, delay stub 2 s.
- Skill `kafka-consumer`.

**Decisions** ([ADR 0011](decisions/0011-news-outbox-relay-key-and-idempotency.md))
- K1 polling relay (not Debezium); K2 one message per item, key = first-fetched ticker, payload ids only; K3 status
  check with conditional write. Outbox rows only for `RECEIVED`; published rows kept until M6 retention.

**AI concepts introduced / explained**
- None new (no LLM in this slice). Engineering concepts: transactional outbox, at-least-once delivery, idempotent
  consumer, partition key and ordering, dead-letter topic, `SKIP LOCKED` for concurrent relays.

**Domain questions added** (also in PLANNING)
- An item whose message reaches the DLT stays `RECEIVED` and is never re-sent: sweep, DLT replay, or both?
- `NewsIngested` carries `ticker` (Kafka key); DESIGN 6.4 sketch lacks it. Update DESIGN?

**Open questions / blockers**
- Settled at session end: `local` keeps relay and consumer on (connection warnings without Kafka accepted);
  DESIGN 6.4, 7.1 and 18 updated for ADR 0011; DLT'd items will be picked up by a sweep of old `RECEIVED` items
  (task added to slice 6).

**Next session**
- M1 slice 4: decide L1–L6 and R1, then the first LLM adapter by hand (replaces `PlaceholderNewsClassifier`).

**Proposed commit message**
> feat(news): send ingested news to Kafka via transactional outbox with idempotent consumer and DLT

---

## Session 8 — 2026-10-23 — M1 slice 2: real ingest and labelled headline set

**Phase:** M1 / slice 2 (last task; no application code changed, no LLM calls from the app)
**Goal:** Run a 30-day Finnhub ingest, export headlines and label them for the golden set and few-shot pool.

**Done**
- Finnhub key in the git-ignored `.env` (the full 40-character key; each 20-character half returns 401).
- 30-day ingest against the local Compose Postgres: 1,908 new, 53 near-duplicates (`SKIPPED`), 255 already known,
  no failed tickers. Only the 9 companies held by the synthetic portfolios appear.
- Random export: 200 rows (150 golden / 50 few-shot). It was 84% `NEUTRAL`, 77% `LOW` and had only 5 `HIGH` golden
  rows, because Finnhub tags tickers loosely (most items are passing mentions or unrelated).
- Stratified company sample: `export_company_headlines.sql` (headlines naming the held company) and
  `append_company_sample.py` (stdlib; skips labelled rows, 16 per ticker, 3:1 golden/few-shot). New `sample` column
  (`random` / `company`). Total 344 rows: 258 golden, 86 few-shot. Golden: 18 `HIGH`, 58 `MEDIUM`, 19 `NEGATIVE`,
  38 `POSITIVE`; rare event types still thin (`GUIDANCE` 4, `REGULATORY` 3, `LITIGATION` 3, `M_AND_A` 2,
  `MANAGEMENT` 0).
- Labels drafted by Claude using the agreed definitions, spot-checked by the maintainer (about 40 rows, no disagreements). The
  provenance is recorded in `evals/labelling/README.md`, because an LLM-drafted golden set can share the
  classifier's biases.
- Label definitions written into `evals/labelling/README.md`. Fixed one stray `split` value with leading spaces.
- Checked the 7 labelled same-event pairs against pg_trgm: headline similarity 0.09–0.49, all below the 0.6 threshold.

**Decisions** ([ADR 0010](decisions/0010-golden-set-labelling.md))
- Relevance is judged relative to the single ticker ("would an RM whose client holds it want to see it this morning?").
- Multi-ticker items: one label from the view of the most affected ticker, named in `notes`.
- Sentiment = likely price effect for a shareholder, not tone; opinion/prediction pieces with no new facts are `NEUTRAL`.
- Golden set = random + stratified company sample; metrics reported per class and on `random` rows alone.

**AI concepts introduced / explained**
- Golden set independence: if the same kind of model labels the data and is evaluated on it, the eval measures
  agreement rather than correctness, so label provenance must be recorded and a human must review.
- Class imbalance vs macro F1: macro F1 averages per-class scores, so a class with 5 examples makes the metric noise.
  Stratified sampling fills rare classes; the `random` subset keeps the real distribution measurable.
- Lexical vs semantic dedup: trigram similarity catches re-syndicated headlines, not the same event in other words.

**Domain questions added** (also in PLANNING)
- Same-event duplicates are invisible to trigram dedup (0.09–0.49 on real pairs). Semantic dedup later?
- `EventType` has no home for analyst rating changes or customer contracts (both common). Add `ANALYST` / `CONTRACT`?

**Open questions / blockers**
- Event-type metric in slice 8 (E1): too few rare-class rows for macro F1; accuracy + per-class counts, or a longer
  ingest (free tier: 1 year) to collect rare events.
- The Finnhub key was pasted in chat; consider regenerating it.
- Publishing the golden set (licence) still open.

**Next session**
- M1 slice 3: decide K1 (outbox relay vs Debezium), K2 (Kafka key for multi-ticker news), K3 (idempotency store).

**Proposed commit message**
> chore(evals): add stratified company sample and label definitions for headline labelling

---

## Session 7 — 2026-10-21 — M1 slice 2: news domain, Finnhub ingest, dedup

**Phase:** M1 / slice 2 (no LLM calls)
**Goal:** Fetch company news for held tickers from Finnhub, drop exact and near-duplicates, store the rest as `RECEIVED`.

**Done**
- Finnhub checked: `company-news` is for North American companies, the free tier has 1 year of history, about
  60 calls/min (secondary sources) and a 30/s hard cap; the licence is personal use, no redistribution, and data
  must be deleted when the subscription ends.
- `news` domain: DESIGN 6.3 types plus `FetchedNews`, `UrlHash` (SHA-256 of the normalised URL), `DedupPolicy`,
  `IngestPolicy`, `HeldInstrument`, `IngestSummary`, `NewsSourceUnavailableException`. Ports `NewsIngest`,
  `NewsSource`, `NewsRepository`, `HeldInstruments`.
- `NewsIngestService`: held companies only (ETFs skipped), UTC lookback window (2 days), oldest first, per-ticker
  failures reported without stopping the run, misconfiguration (no key / 401) stops it.
- Flyway V9: `news_items` (unique `url_hash`, `duplicate_of_id` + CHECK that duplicates are `SKIPPED`) and
  `news_item_tickers` (one article, several tickers).
- `FinnhubNewsSource`: `RestClient` with socket timeouts, key in the `X-Finnhub-Token` header, Spring core
  `RetryTemplate` on 429/5xx/I/O (first use of ADR 0005; API checked in the Spring Framework 7 docs).
- `FacadeHeldInstruments` over `PortfolioFacade` + new `MarketFacade.getInstrument` (ETF check).
- `NewsFacade.ingest`; `NewsStartupIngest` (`briefwise.news.ingest.on-startup`, off by default) as a stopgap trigger.
- Tests: domain, service (Mockito, incl. UTC vs Zurich date), `FinnhubNewsSourceTest` (WireMock: OK, malformed
  items, 429 retry, 503, timeout, malformed body, 401, no key), `NewsRepositoryAdapterIT` (real pg_trgm, the D1
  example pairs), `NewsFacadeIT` (seeded portfolios end to end, rerun is idempotent). One shared WireMock server in
  `AbstractIntegrationTest` keeps a single Spring context. `./mvnw verify`: 118 unit + 51 IT green.
- `evals/labelling/`: export SQL (150 golden / 50 few-shot, fixed seed, round-robin over tickers) and instructions;
  tested on a throwaway container with synthetic rows. CSV exports are git-ignored.

**Decisions** (link ADRs)
- [ADR 0009](decisions/0009-news-dedup-and-etf-news.md): D1 = 0.6 within 48 h, same ticker; near-duplicates stored
  `SKIPPED` with `duplicate_of_id`; ETFs get no news for now (general news as `MACRO` is the first option for M4);
  no trigram index on the headline (the query is narrowed by ticker + window first).
- New test dependency: `org.wiremock:wiremock-standalone` 3.13.2 (latest stable; 4.0 is beta; shaded, no Jetty clash).
- `SimpleClientHttpRequestFactory` instead of the JDK client factory: the JDK factory's read timeout covers the
  whole body read and showed up as a non-retried "Stream closed" error.

**AI concepts introduced / explained**
- Trigram similarity (pg_trgm) as a free, deterministic near-duplicate detector, with a table of real scores; why
  the error direction matters (a wrong merge hides news, a missed duplicate costs a fraction of a cent);
  paraphrases need embeddings, deferred until the eval shows a need.
- Eval leakage: golden and few-shot rows split once with a fixed seed and never mixed; labels before model output.

**Domain questions added** (also in PLANNING)
- Can the golden set (real Finnhub headlines) be committed once the repo is public?
- A `SKIPPED` near-duplicate later fetched for a second ticker stays skipped for that ticker too.

**Open questions / blockers**
- You: get a Finnhub key, run the 30-day ingest and the export (`evals/labelling/README.md`), then label. Slice 4
  few-shot and slice 8 eval depend on it.
- The ingest has not run against live Finnhub yet; only WireMock with Finnhub's documented response shape.
- `FINNHUB_API_KEY` GitHub Secret: add it with the pipeline workflow (slice 6).

**Next session**
- M1 slice 3: decide K1 (outbox relay vs Debezium), K2 (Kafka key for multi-ticker news; note one item now has
  several tickers), K3 (idempotency store); spring-kafka + testcontainers-kafka (ask first); outbox table.

**Proposed commit message**
> feat(news): ingest Finnhub company news with URL and headline deduplication

---

## Session 6 — 2026-10-21 — M1 slice 1: aiops foundation (generation log, budget gate, cost summary)

**Phase:** M1 / slice 1 (no LLM calls)
**Goal:** Give every future LLM call a log entry, a cost and a daily USD budget gate.

**Done**
- Convention: every milestone is split into slices before its first session (CLAUDE.md "Planning", commit
  `9b844a4`). Following it, K1–K3 moved to slice 3 and D1 to slice 2.
- Flyway V7 `ai_generation_log`, V8 `ai_daily_usage` (UTC day x feature, unique key).
- `aiops` layers: domain (`ModelPrice`, `PriceList`, `DailyBudgets`, `BudgetStatus`, `DailyUsage`, `CostSummary`,
  `NewGeneration`), ports, package-private services, `AiopsRepositoryAdapter` (JPA insert for the log; atomic
  `INSERT ... ON CONFLICT DO UPDATE ... RETURNING` for daily totals), `AiopsProperties` + `AiopsConfig`.
- `AiopsFacade`: `recordGeneration`, `ensureBudgetAvailable`, `checkAndRecordUsage`, `getCostSummary`.
- `UsageLimitExceededException` (in `shared`) -> HTTP 429 `ProblemDetail` with `feature`.
- Pricing in `application.yml` (Haiku 5.5 0.10/0.50, Sonnet 5.5 2/10 USD per 1M tokens, via the claude-api skill);
  budget `news-classification: 0.10` USD/day. Shared `ClockConfig` (UTC clock bean).
- Tests: domain, service (Mockito, incl. UTC-vs-Zurich date), `ApiExceptionHandlerTest` (429),
  `AiopsFacadeIT` (6 cases). `FlywayBaselineIT` expects 8 migrations. `./mvnw verify`: 81 unit + 43 IT green.

**Decisions** (link ADRs)
- [ADR 0008](decisions/0008-llm-daily-budget-gate.md): USD per feature per UTC day; pre-check + post-record;
  unknown feature/model fails closed.
- Daily totals stay on JDBC (upsert needs SQL; reads kept on the same row mapper). Accepted trade-off:
  `ai_daily_usage` is not covered by `ddl-auto: validate`, only by `AiopsFacadeIT`.
- No aiops HTTP endpoint until the M6 Admin UI.

**AI concepts introduced / explained**
- Tokens and per-token pricing (input vs output priced separately; output 5x on Haiku).
- Generation log as audit trail, later replay cache and eval data.
- Budget gate as a hard cap in code, before the provider's Console limit; overshoot of one in-flight call.
- Prompt-cache tokens priced differently: deferred to L5 (slice 4).

**Domain questions added** (also in PLANNING)
- Should `ai_generation_log` reference the business object it was generated for (news item, brief)?

**Open questions / blockers**
- L4 (slice 4): Haiku 5.5 rejects non-default `temperature` (HTTP 400), so DESIGN's "temperature 0" for
  classification is not possible as written.
- Prices are hand-copied (checked 2026-10-21); re-check when models change.

**Next session**
- M1 slice 2: decide D1 (dedup threshold + window) and the ETF news question, check Finnhub free tier, news domain,
  `news_items`, Finnhub adapter with WireMock (new dependency: ask first).

**Proposed commit message**
> feat(aiops): add generation log, daily USD budget gate and cost summary

---

## Session 5 — 2026-10-19 — Close M0: first CI run of all three jobs

**Phase:** M0 / loose ends (no feature code)
**Goal:** Get `app-verify`, `quant-verify` and `ui-verify` green on GitHub before M1.

**Done**
- Locally with npm 11.21.1 (CI's npm): `npm ci`, lint, typecheck, API types, 11 tests, build green; the lockfile
  written by npm 9 needed no regeneration (it already holds the Linux native bindings). `./mvnw verify` green.
- PR #2 (`feat/m0-completion` -> `master`): CI had not started because the PR conflicted with `master` (the CI setup
  was squash-merged as `8ca8c13`, the branch still had the original commit). Rebased onto `master`, so the duplicate
  was dropped and the history is linear (no merge commits).
- `quant-verify` failed: `astral-sh/setup-uv@v10` does not exist (setup-uv has no floating major tags after v7).
  Pinned `@v10.3.0`. All three jobs green on the PR (58 unit + 38 IT, 7 pytest, 11 Vitest).
- Environment: `gh` 2.102.0 installed (winget, `--source winget`), git `http.sslBackend=schannel` (Avast TLS).

**Decisions** (link ADRs)
- No ADR. Git workflow: linear history, rebase instead of merge; merge PRs with "Rebase and merge".

**AI concepts introduced / explained**
- None.

**Domain questions added** (also in PLANNING)
- None.

**Open questions / blockers**
- Add `quant-verify` and `ui-verify` as required checks in the `master` ruleset; consider "Require linear history".
- Local Node 24.14.1 < 24.15 (jsdom engine warning); stray `metrics-registry` npm config.

**Next session**
- Merge PR #2, then start M1 (news pipeline) with its decision points; UI slice: News feed, `AiMarker`, router.

**Proposed commit message**
> docs: record first green CI run of all three jobs

---

## Session 4 — 2026-10-18 — M0 UI skeleton, OpenAPI contract, ui-verify CI

**Phase:** M0 / UI skeleton ([ADR 0007](decisions/0007-ui-delivery-strategy.md))
**Goal:** A running `ui/` with design tokens, API client and a status page, typed from the backend's OpenAPI spec,
checked in CI.

**Done**
- PLANNING: hour estimates removed from the UI lines.
- Backend: springdoc 3.1.1 (`/v3/api-docs` in `local`/`test` only, sorted + pretty-printed), `OpenApiConfig`
  (relative server URL so the spec is machine-independent), `OpenApiSpecIT` (rewrites `docs/openapi.json` and fails
  on a difference), `server.address: 127.0.0.1` in `local`.
- `ui/`: Vite 8 + React 19 + TypeScript 5.9.3 + Tailwind 4, Node 24 (`.nvmrc`), Vite proxy `/api` + `/actuator`
  -> `127.0.0.1:8080`. DESIGN 15 tokens in `@theme`, self-hosted Inter / IBM Plex Mono.
- `api/client.ts` (correlation ID per request, `ProblemDetail` -> `ApiError` with the server-logged ID, status 0 =
  unreachable), `api/useApi.ts` (derived loading state, abort on unmount), generated `api/schema.d.ts` + `types.ts`.
- Components `AppShell`, `Amount` / `Percent` (arrow + colour for changes), `Loading` / `Empty` / `ErrorPanel`;
  `StatusPage` (API health + portfolios with largest position).
- ESLint (typescript-eslint, react-hooks 7 incl. React Compiler rules, ban on `dangerouslySetInnerHTML`, proven to
  fire on a throwaway file). Vitest: 11 tests (formatters, client, page success/empty/error).
- CI `ui-verify` job; Dependabot `npm` with groups and an ignore on TypeScript majors.
- Build: `./mvnw verify` green (58 unit incl. `ArchitectureTest`, 38 integration incl. `OpenApiSpecIT`); UI
  typecheck, lint, tests and build green. Real stack checked: through the Vite proxy `/api/portfolios` 200 with the
  correlation ID echoed, health `UP`, app listening on `127.0.0.1:8080` only. Stack stopped afterwards.

**Decisions** (link ADRs)
- Everything follows [ADR 0007](decisions/0007-ui-delivery-strategy.md). Small, no ADR: amounts render as
  `1,234.50 USD` (ISO code after the number); `Percent` takes percent points (weights are fractions, callers x100);
  OpenAPI generated with `--properties-required-by-default` because springdoc marks no record field as required.

**AI concepts introduced / explained**
- None (no LLM code). Groundwork for later AI screens: `ErrorPanel` shows the correlation ID that will also tag
  LLM calls in `ai_generation_log`, and the lint ban on HTML rendering protects against untrusted LLM output.

**Domain questions added** (also in PLANNING)
- None.

**Open questions / blockers**
- `ui-verify` has not run on GitHub yet; the lockfile was written by npm 9.7.2 while CI uses npm 11 (regenerate
  with a newer npm if `npm ci` fails).
- Local Node 24.14.1 < 24.15 wanted by a jsdom dependency (warning only); update Node, then Node 26 after 2026-10-28.
- Spec shows `*/*` response content (controllers declare no `produces`) and `riskProfile` as a plain string, not an
  enum. Decide when M1 controllers are written.
- `JAVA_HOME` / `JAVA_TOOL_OPTIONS` are user-level variables but were not inherited by this shell; set per command.

**Next session**
- Push and check `app-verify`, `quant-verify` and `ui-verify` on GitHub.
- Start M1 (news pipeline) with its decision points; UI slice: News feed, `AiMarker`, router.

**Proposed commit message**
> feat: add UI skeleton with OpenAPI-generated types and ui-verify CI

---

## Session 3 — 2026-10-18 — UI delivery planning (docs only)

**Phase:** M0 / planning (no application code)
**Goal:** Decide when and how each UI screen is built, with CI, tests and serving per profile.

**Done**
- Audit of DESIGN 15 vs PLANNING: no UI tasks, no login screen, no UI states, undefined AI-marker scope,
  `EventSource` cannot send auth/correlation headers, no Java/TS contract, no rule against rendering LLM output as
  HTML, `demo` Compose profile missing although ticked.
- UI tasks placed under M0-M6 in PLANNING (~54 h total); DESIGN 15, 12.1, 14.1, 14.2 and 16 updated.
- npm versions verified on the registry (listed in ADR 0007); springdoc 3.1.1 checked on Maven Central (built
  against Spring Boot 4.1.0).

**Decisions** (link ADRs)
- [0007](decisions/0007-ui-delivery-strategy.md) thin vertical slices; Spring serves the UI in `demo`; JWT in an
  httpOnly cookie + CSRF; OpenAPI-generated TS types; hand-rolled `useApi`; SSE progress for briefs; Approve
  blocked while violations are open; AI marker never removed; TypeScript pinned to 5.9.3; nothing planned to be cut.
- Dependencies approved for M0 (not installed yet): the M0 npm list in ADR 0007, springdoc-openapi 3.1.1,
  openapi-typescript 7.13.0.

**AI concepts introduced / explained**
- SSE token streaming: the LLM answer is sent piece by piece, so the RM reads within ~1 s instead of waiting
  ≤10 s. Trade-off: citation validation runs only at the end, so text is provisional until the `done` event.

**Domain questions added** (also in PLANNING)
- Should an RM be able to override open compliance violations with a written justification?

**Open questions / blockers**
- Milestone durations are not recorded anywhere, so the UI share per milestone cannot be stated as a percentage.
- Global npm is 9.7.2 (old for Node 24); CI uses the bundled npm.

**Next session**
- Build the M0 UI skeleton (PLANNING "UI skeleton"), then start M1.

**Proposed commit message**
> docs: add UI delivery strategy (ADR 0007) and plan UI slices per milestone

---

## Session 2 — 2026-10-18 — M0 completion: ADRs, remaining contexts, shared kernel, quant/ and price snapshot

**Phase:** M0 / last open items
**Goal:** Close M0: decisions as ADRs, skeletons for the remaining contexts, shared kernel, Python `quant/`,
market prices with a Java loader, and verification of the logging and Compose items left open in Session 1.

**Done**
- ADRs 0004-0006 (see below). Environment: TLS workaround replaced by a user-level `JAVA_TOOL_OPTIONS`
  (`Windows-ROOT` trust store, because Avast scans HTTPS), `UV_SYSTEM_CERTS=1` for uv; uv and Python 3.12 installed.
- Shared kernel: `SourceType`, `Citation`, `Money`, `TokenCount` (+ unit tests).
- Skeletons (empty facade + `*FacadeIT`) for news, research, risk, brief, compliance, aiops, access. `jobs` and `mcp`
  get no facade until their first adapter.
- `quant/` (uv, Python 3.12, pandas 3.0.6, yfinance 1.7.0, pytest, ruff): `universe.py`, `prices.py`
  (refresh script), 7 offline tests. `data/prices/`: 36 CSV files, 45,180 rows, 2021-10-18 to 2026-10-16.
- CI: `quant-verify` job; Dependabot entry for uv. (App job was already green; `quant-verify` not yet run on GitHub.)
- `market`: V6 (25 more instruments, 36 total), `PriceSnapshotImport` / `PriceSnapshotSource` ports, CSV reader,
  idempotent batch insert (`ON CONFLICT DO NOTHING`), `MarketFacade.importPriceSnapshot()`, startup import in
  `local` and `demo` only.
- `JsonLoggingIT`: JSON line with `correlationId` under the `job` profile.
- Compose stack started: Postgres healthy, Kafka started, Ollama answers; app in `local` profile starts on it
  (health UP, 36 instruments / 45,180 prices loaded). Containers stopped afterwards.
- Bug found only by starting the app for real: `Path`-typed config property with a relative default failed to bind
  in a web context. Now a `String` + `PriceSnapshotPropertiesTest` (web-context runner) as regression test.
- Build: `./mvnw verify` green: `ArchitectureTest` included, 37 integration tests.

**Decisions** (link ADRs)
- [0004](decisions/0004-market-price-source-yfinance-snapshot.md) yfinance refresh script + committed CSV snapshot
  (`close` = adjusted close; a refresh rewrites history, the import never updates stored closes).
- [0005](decisions/0005-resilience-spring-retryable.md) Spring core retry first, Resilience4j later.
- [0006](decisions/0006-facade-views-and-public-surface-conventions.md) facade view records, public-surface rules.
- Not in an ADR (small): `SourceType` values; snapshot import runs on startup only in `local`/`demo`.

**AI concepts introduced / explained**
- None new in code (no LLM calls yet). Data side of the RAG/forecast pipeline: prices come from a reproducible
  snapshot so the quant batch and tests never depend on a live market API.

**Domain questions added** (also in PLANNING)
- Adjusted close rewrites history on every refresh, but the import never updates: reset or add an upsert mode?
- Instrument universe is defined twice (`universe.py` and V4/V6): how to keep them in sync?

**Open questions / blockers**
- `quant-verify` CI job has not run on GitHub yet (push needed, done by you).
- `demo` profile not verified end to end; Ollama has no model pulled yet.
- `docs/DESIGN.md` has an uncommitted one-line change (blank line after the title removed) that was not made by
  this session; check whether you want it.
- Optional, awaiting approval: Jupyter as an optional dependency group in `quant/`; README note on running behind Avast.

**Next session**
- Start M1 (news ingestion and classification). First decisions to name: classification approach
  (workflow vs agent), model choice, structured output, Spring AI 2.0 setup (verify APIs in docs), Kafka topic design.
- Verify the Spring Framework 7 core retry claim in ADR 0005 when the first adapter is written.

**Proposed commit message**
> feat: complete M0 with remaining contexts, shared kernel, quant snapshot and price loader

---

## Session 1 — 2026-10-16 — M0 step 1: Spring Boot skeleton, architecture rules, portfolio + market

**Phase:** M0 / project bootstrap, architecture, data (first slice)
**Goal:** A green `./mvnw verify` on a Spring Boot 4 app with profiles, config, cross-cutting concerns, Flyway
baseline, ArchUnit rules and the first two bounded contexts.

**Done**
- Verified GA versions on Maven Central (Boot 4.1.1, Spring AI 2.0.1, Spring Kafka 4.1.1, Testcontainers 2.0.5,
  ArchUnit 1.5.1, Flyway 12.4.0, MapStruct 1.6.3, logstash-logback-encoder 9.0, Maven 3.10.0).
- Moved the IntelliJ skeleton into `app/` (`com.briefwise`), Maven wrapper 3.10.0, Surefire `*Test` / Failsafe `*IT`.
- `BriefwiseProperties` (execution.mode, jobs.*, llm.provider/replay, cors; config only), profiles
  local/cloud/job/demo/test, `local` default (proved by `DefaultProfileIT`), actuator health.
- Cross-cutting: `CorrelationIdFilter` (+ MDC, unsafe values replaced), CORS, `ApiExceptionHandler` (404/400 as
  ProblemDetail), `logback-spring.xml` (human-readable vs JSON).
- Flyway V1-V5: extensions (vector, pg_trgm), portfolio schema, market schema, 11 instruments, 3 synthetic portfolios.
- Contexts `portfolio` and `market` with facades, ports, package-private services, JPA + MapStruct adapters,
  controllers; `docs/api.http`.
- `ArchitectureTest` with 4 rules; each proven to fail on a deliberately bad class, then the classes were deleted.
- `docker-compose.yml` (pgvector 0.8.7-pg16, Kafka 4.3.1 KRaft, Ollama 0.40.5) and `.env.example`.
- Build: `./mvnw clean verify` green: 41 unit tests + 25 integration tests (Testcontainers).

**Decisions** (no ADR written yet; proposals below)
- Spring Boot 4.1.1; Spring AI 2.0.1 deferred to M1 (not needed while `llm.provider` is config only).
- Facades return nested view records (`PortfolioFacade.PortfolioView`, ...); other contexts may import only the
  facade and its nested types (strict reading of "the facade is the ONLY class").
- Rule 4 wording: public top-level classes of a context = facade, `domain.port`, `domain.model`, `domain.event`
  (domain types must be public for the adapters; rule 2 keeps other contexts out).
- Tickers are plain symbols across contexts (no FK from `positions` to `instruments`).
- Daily prices store `close` and `volume` only; OHLC/adjusted close wait for the price-source decision.

**AI concepts introduced / explained**
- Replay provider (`briefwise.llm.provider=replay`): a `ChatModel` decorator that answers from earlier recorded
  responses (looked up by hash of model + prompt version + input) instead of calling an LLM. Why here: CI and the
  demo become free and deterministic. Trade-off: it only knows prompts that were recorded, hence `on-miss: fail|fallback`.
  Config only so far; no behaviour.

**Domain questions added** (also in PLANNING)
- Position `weight` is stored; should it be derived from quantity x latest price (stale-weight risk)?
- Risk profile sits on the client; what if one client has portfolios with different mandates?
- Facade view records duplicate domain records: acceptable cost, or share read models via `shared`?

**Open questions / blockers**
- JSON logging (`cloud`/`job`) is configured but not exercised by any test yet.
- `docker-compose.yml` only validated with `docker compose config`; the stack was not started.
- Environment: Java's trust store does not trust this machine's TLS chain (curl and Maven fail). Worked around per
  session with `MAVEN_OPTS=-Djavax.net.ssl.trustStoreType=Windows-ROOT` and `JAVA_HOME`; nothing was changed
  globally. `./mvnw` needs both in your shell.
- Resilience library ADR (Resilience4j vs `@Retryable`) still open.

**Next session**
- Remaining M0: other 10 context skeletons, shared kernel (`Money`, `Citation`, `TokenCount`), market price source
  and ~30 companies, resilience ADR, CI workflow, Dependabot, `quant/` placeholder, run the compose stack.

**Proposed commit message**
> feat: add Spring Boot 4 app skeleton with portfolio and market contexts

---

## Session 0 — 2026-10-16 — Documentation and Claude Code setup

**Phase:** M0 / documentation only (no application code)
**Goal:** Create CLAUDE.md, planning docs, first ADRs, skills, .gitignore, README stub.

**Done**
- CLAUDE.md, PLANNING.md, PROGRESS.md
- ADRs 0001-0003
- Skills: new-bounded-context, flyway-migration, adr, session-wrap-up
- .gitignore extended, README stub

**Decisions**
- Maven; app in `app/`; tests mirror main packages, `*Test` unit / `*IT` integration.
- [ADR 0001](decisions/0001-record-architecture-decisions.md), [0002](decisions/0002-execution-modes-and-cost-control.md), [0003](decisions/0003-runtime-github-actions-and-neon.md)

**AI concepts introduced / explained**
- None (no code).

**Open questions / blockers**
- Root `pom.xml` / `src/` (`org.example`) must be moved to `app/` and renamed `com.briefwise`.

**Next session**
- M0 bootstrap: move skeleton, verify versions, Spring Boot 4 app, `ArchitectureTest`.

**Proposed commit message**
> docs: add CLAUDE.md, planning docs, ADRs 0001-0003 and Claude Code skills
