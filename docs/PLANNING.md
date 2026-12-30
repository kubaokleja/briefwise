# Planning

Task tracker. Source of truth for scope: [DESIGN.md](DESIGN.md). Tick boxes at the end of each session
(`session-wrap-up` skill). AI decision points are listed in [DESIGN 8](DESIGN.md#8-ai-and-engineering-decision-points).

## Targets

| Milestone | Target |
|---|---|
| M3 (all 8 slices) | 2027-01-17 |
| AI experiments | 2027-01-31 |
| M4 | 2027-03-14 |
| M5 | 2027-04-11 |
| M6 | 2027-05-02 |
| Portfolio ready | 2027-05-16 |
| Improvements | 2027-05-30 |

## M0 (F1) — Skeleton

Goal: bounded contexts, synthetic portfolios, market data, CI from the first commit
([DESIGN 5](DESIGN.md#5-features-and-milestones)).

### Documentation and Claude Code setup
- [x] `CLAUDE.md`
- [x] `docs/PLANNING.md`, `docs/PROGRESS.md`
- [x] ADR 0001 record-architecture-decisions
- [x] ADR 0002 execution-modes-and-cost-control
- [x] ADR 0003 runtime-github-actions-and-neon
- [x] Skills: `new-bounded-context`, `flyway-migration`, `adr`, `session-wrap-up`
- [x] `.gitignore`, `README.md` stub

### Project bootstrap
- [x] Move IntelliJ skeleton (`pom.xml`, `src/`) into `app/`; rename `org.example` -> `com.briefwise`; Maven wrapper
- [x] Verify current GA versions (Java 25, Spring Boot 4, Spring AI 2.0.x); confirm each dependency with me (Spring AI + Kafka deps deferred to M1)
- [x] Decide resilience library (Resilience4j vs `@Retryable`) -> [ADR 0005](decisions/0005-resilience-spring-retryable.md)
- [x] `application.yml` with `briefwise.*` properties ([13.2](DESIGN.md#132-execution-modes-feature-toggles)); `BriefwiseProperties`
- [x] Profiles `local`, `cloud`, `job`, `demo`, `test` (default + `test` exercised by tests; `cloud`/`job`/`demo` not yet run)
- [x] Structured logging (human-readable local, JSON in `cloud`/`job`) + `X-Correlation-ID` filter and MDC (filter + MDC tested; `JsonLoggingIT` checks the JSON line incl. `correlationId` under the `job` profile)

### Architecture
- [x] Package skeleton for the 12 contexts ([6.2](DESIGN.md#62-bounded-contexts)): facade-only skeletons for news, research, risk, brief, compliance, aiops, access (layers added with first content, option A); `jobs` and `mcp` have no facade and appear with their first adapter (they are already in the ArchUnit list)
- [x] `shared` kernel: `Ticker`, `Money`, `Citation` (+ `SourceType`), `TokenCount`
- [x] `ArchitectureTest` (domain purity, facade-only access, package-private services, public only facades/ports); each rule proven to fail

### Data
- [x] Flyway baseline; `ddl-auto: validate`
- [x] `portfolio`: clients, portfolios, positions; 3-5 synthetic portfolios seeded (3 seeded)
- [x] `market`: instruments, prices, returns; 30 US companies + 6 ETFs (V4+V6); price source [ADR 0004](decisions/0004-market-price-source-yfinance-snapshot.md): `quant/` refresh script, snapshot `data/prices/` (2021-10-18..2026-10-16), Java CSV importer (`MarketFacade.importPriceSnapshot`, on startup in `local`/`demo`)
- [x] Facades: `PortfolioFacade` (`getPortfolio`, `listPortfolios`, `getHoldings`), `MarketFacade` (`getPriceHistory`, `getDailyMove`)
- [x] Facade `@SpringBootTest` + Testcontainers tests (`*IT`); `docs/api.http` for portfolio and market

### Infrastructure and CI
- [x] `docker-compose.yml`: Postgres + pgvector, Kafka (KRaft), Ollama; `demo` profile (stack started 2026-10-18: Postgres healthy, Kafka broker started, Ollama 0.40.5 answers; app in `local` profile starts on it, health UP, snapshot loaded 45,180 rows)
- [x] `.github/workflows/ci.yml`: build, unit tests, ArchUnit, Testcontainers (Postgres + Kafka) (`app-verify`, `quant-verify`, `ui-verify` green on GitHub, PR #2; Kafka IT comes with M1)
- [x] Dependabot (Maven, GitHub Actions, uv done; npm entry added with `ui/`)
- [x] Python `quant/` with uv + ruff + pytest and a `quant-verify` CI job (7 offline tests; green on GitHub)
- [x] UI delivery strategy -> [ADR 0007](decisions/0007-ui-delivery-strategy.md)
- [x] `server.address=127.0.0.1` in `local` (admin endpoint is open until M4 auth)

### UI skeleton ([ADR 0007](decisions/0007-ui-delivery-strategy.md))
- [x] `ui/`: Vite + React + TypeScript 5.9.3, Node 24 in `.nvmrc`, Vite proxy `/api` + `/actuator` -> :8080
- [x] Design tokens from [DESIGN 15](DESIGN.md#15-ui-design) (Tailwind `@theme`, dark default), self-hosted Inter / IBM Plex Mono, tabular figures
- [x] API client: `X-Correlation-ID` per request, `ProblemDetail` -> `ApiError` with correlation ID, `useApi` hook
- [x] Components: `AppShell`, `Amount` / `Percent`, `Loading` / `Empty` / `ErrorPanel`
- [x] Status page: health + portfolio list
- [x] OpenAPI: springdoc 3.1.1 (`local`/`test` only), `OpenApiSpecIT` vs committed `docs/openapi.json`, openapi-typescript -> `ui/src/api/schema.d.ts`
- [x] ESLint (typescript-eslint, react-hooks, ban `dangerouslySetInnerHTML`); Vitest tests for API client and formatters
- [x] CI `ui-verify` (npm ci, lint, typecheck, API types up to date, test, build); Dependabot `npm` for `/ui` (grouped) (green on GitHub)

## M1 (F2) — News pipeline

Goal: ingest news via outbox + Kafka, deduplicate, classify with an LLM (structured output, generation log, budget,
replay), daily portfolio summary, daily scheduled pipeline, classification eval ([DESIGN 5](DESIGN.md#5-features-and-milestones),
[7.1](DESIGN.md#71-news-pipeline-m1)). Branch `feat/m1-news-pipeline`. One slice per session, in this order; each ends
with `./mvnw verify` green. Decision points are settled at the start of the slice that first needs them (ADR via `adr`).

### Slice 1 — aiops foundation (no   LLM)
- [x] Decide B1 budget unit, gate shape, day boundary -> [ADR 0008](decisions/0008-llm-daily-budget-gate.md) (USD per feature per UTC day, pre-check + post-record, fail closed)
- [x] Flyway: `ai_generation_log` (prompt, response, model, `prompt_version`, tokens, cost, latency, correlation ID) (V7), daily usage per feature (V8 `ai_daily_usage`)
- [x] Model pricing in `application.yml` (`briefwise.aiops.pricing`, Haiku 5.5 + Sonnet 5.5); cost per call (`ModelPrice`)
- [x] `AiopsFacade.recordGeneration`, `ensureBudgetAvailable` (added, ADR 0008), `checkAndRecordUsage` (daily budget per feature, B1), `getCostSummary`
- [x] `UsageLimitExceededException` -> HTTP 429 ProblemDetail; job step marked `SKIPPED` (slice 6)
- [x] Unit tests + facade `*IT`; no aiops endpoint until the M6 Admin UI, so no `api.http`

### Slice 2 — News domain, Finnhub ingest, dedup
- [x] Decide D1 dedup threshold + window -> [ADR 0009](decisions/0009-news-dedup-and-etf-news.md) (0.6 within 48 h, same ticker; near-duplicates stored `SKIPPED`; ETFs skipped for now)
- [x] Check current Finnhub free-tier limits and licence (~60 calls/min, 30/s cap, NA companies, 1 year history; personal use, no redistribution); `FINNHUB_API_KEY` in `.env.example` (GitHub Secret: slice 6, with the workflow)
- [x] Domain: `NewsItem`, `NewsStatus`, `NewsClassification`, `Sentiment`, `Relevance`, `EventType` ([6.3](DESIGN.md#63-domain-model-sketch)); plus `FetchedNews`, `UrlHash`, `DedupPolicy`, `IngestPolicy`, `HeldInstrument`, `IngestSummary`
- [x] Flyway V9: `news_items` (URL hash unique) + `news_item_tickers`; no trigram index on headline (not used by the dedup query, ADR 0009)
- [x] Finnhub adapter (`RestClient`, key in header, `RetryTemplate` on 429/5xx/timeout per ADR 0005) for held companies only; WireMock tests (wiremock-standalone 3.13.2)
- [x] Dedup: URL hash + pg_trgm headline similarity (D1); `NewsRepositoryAdapterIT` pins the example pairs
- [x] `NewsFacade.ingest` (+ `MarketFacade.getInstrument` for the ETF check); facade `*IT`
- [x] Export headlines for labelling (golden set + separate few-shot pool), labelled before any model output: 344 rows (200 random + 144 stratified company sample; 258 golden / 86 few-shot), drafted by Claude and spot-checked (provenance in `evals/labelling/README.md`)

### Slice 3 — Outbox and Kafka
- [x] Decide K1 outbox relay vs Debezium ([DESIGN 18](DESIGN.md#18-open-questions)), K2 Kafka key for multi-ticker news, K3 idempotency store (processed-messages table vs status check) -> [ADR 0011](decisions/0011-news-outbox-relay-key-and-idempotency.md) (polling relay; one message per item keyed by first-fetched ticker, ids only; status check + conditional write)
- [x] Dependencies: `spring-boot-starter-kafka` (Spring Kafka 4.1.1, kafka-clients 4.2.1) and `testcontainers-kafka` 2.0.5, both Boot-managed
- [x] Flyway V10 `news_outbox` (context-prefixed name); news item + outbox row in one transaction, only for `RECEIVED` items
- [x] Polling relay -> `news.raw` (key per K2, `SKIP LOCKED`, mark after ack, stops at first failed send); `NewsFacade.publishPending`, scheduler behind `briefwise.news.outbox.relay-enabled`
- [x] Idempotent consumer by `newsId` (K3, `NewsFacade.processIngested`); 3 attempts 1 s apart -> `news.raw.DLT`, malformed / unknown item straight to the DLT; placeholder `NewsClassifier` until slice 4
- [x] Testcontainers Kafka IT: happy path, duplicate delivery, retries -> DLT, malformed and unknown -> DLT (`NewsKafkaIT`); outbox adapter IT (`SKIP LOCKED`)
- [x] Skill `kafka-consumer` (pattern now implemented once)

### Slice 4 — Classification: first LLM adapter by hand
- [x] Decide L1–L6, R1 -> [ADR 0012](decisions/0012-news-classification-llm-call.md) (native structured output, Haiku 5.5 / `llama3.1:8b`, 4 synthetic few-shot in the system prompt, effort `low` + `maxTokens` 1024, `SYSTEM_ONLY` 5 min cache, no circuit breaker), [ADR 0013](decisions/0013-untrusted-content-screening-m1.md) (pattern list), [ADR 0014](decisions/0014-classification-output-shape.md) (relevance per holder, per item, `ANALYST`, `subject_id`)
- [x] Dependencies: Spring AI 2.0.2 BOM, Anthropic + Ollama starters; model names in `application.yml` only; `spring.ai.model.chat` per profile
- [x] Prompt in `prompts/news-classification/` (`prompt.properties`: version + SHA-256 guard); stable prefix first, news in a `<news_item>` block
- [x] `ComplianceFacade.screenUntrustedContent` (M1 pattern list, `InjectionSuspected` event)
- [x] Code gate: still `RECEIVED`, a ticker still held (else `SKIPPED`), budget per attempt
- [x] Classification -> `NewsClassification`; invalid structure -> one re-ask -> `UNCLASSIFIED` (reason); generation log (cache tokens, `subject_id`) + `checkAndRecordUsage`; `NewsClassified` event; Flyway V11, V12
- [x] Kafka consumer keeps calling `NewsFacade.processIngested` (now classifies); `classifyPending` moved to slice 6 (with the sweep)
- [x] WireMock tests with hand-written responses: valid, malformed, re-ask, unknown ticker, timeout, 529, budget (`LlmNewsClassifierIT`)
- [x] Relabel analyst rows `OTHER` -> `ANALYST` in the local CSV (22 rows)

### Slice 5 — Replay provider
- [x] Decide L7 normalisation of the replay key -> [ADR 0015](decisions/0015-replay-provider.md) (SHA-256 of feature, model, prompt version, data block; NFC, line endings, whitespace; case kept; hits not logged)
- [x] `ChatClient` advisor instead of a `ChatModel` decorator (ADR 0015); `AiopsFacade.findReplay`, `replay`, `isReplayed`; `on-miss: fail | fallback` (`ReplayMissException` -> item stays `RECEIVED`); Flyway V13 `replay_key`
- [x] `test` and `demo` use `replay` + `fail` (demo: dummy key, discard port); fixture store for `evals/replay/*.jsonl`; `synthetic_news.sql`, `export_replay.sql`, recording procedure in `evals/replay/README.md`
- [x] Recording run (2026-11-07, 0.0020 USD, throwaway DB `briefwise_recording`): `evals/replay/news-classification.jsonl`
  (10) + `news-summary.jsonl` (3); recorded body added as `classification-recorded.json` (+1 IT) beside the
  hand-written edge-case fixture; cache: 2,058 tokens written once, read by the other 9 calls. Fixed on the way:
  `fixtures-dir` failed `local` startup (bound as `String` now), export missed summaries (portfolio subjects)
- [x] Pricing escape after a billed call (found 2026-11-07): adapters priced the echoed model name, so a dated ID
  threw `UnpricedModelException` after billing (up to ~6 paid calls per item) -> [ADR 0019](decisions/0019-price-by-configured-model-and-startup-check.md):
  price by the configured name, echoed ID in `ai_generation_log.response_model` (V16), `AiopsFacade.ensureConfigured`
  at adapter startup, recording failures logged not thrown (classifier, summarizer, batch). `ResourceNotFoundException`
  (pre-call, free) left to the M3 unknown-instrument question
- [x] With the recording run, compare `response_model` with `model`: Anthropic echoed `claude-haiku-5-5` (no dated ID)
- [x] Skill `llm-adapter` (pattern now implemented once)

### Slice 6 — Inbound adapters and daily pipeline
- [x] Decide sweep shape, PROVIDER_ERROR retry, done condition, timeout exit code, admin auth before M4 -> [ADR 0016](decisions/0016-jobs-sweep-and-job-runner.md) (sweep = `classifyPending`, min-age 10m, batch 200, cap 3 -> `RETRIES_EXHAUSTED`, stop at first deferral; PROVIDER_ERROR reopened within 48h; Kafka consumer lag via `Admin`; exit 0/1/2; endpoint open until M4)
- [x] `jobs` context: `JobsFacade.run`, `JobService` (steps ingest -> publish -> drain -> sweep), `POST /api/admin/jobs/{job}/run`; `docs/api.http` (happy path, 404 unknown job, 400 malformed id)
- [x] Scheduler only when `briefwise.execution.mode=scheduled`, guarded by `jobs.<name>.enabled`
- [x] Job runner (`--briefwise.job=news-ingest`): waits for consumer lag 0 or `briefwise.job-runner.max-duration` (15m); exit code via `ExitCodeGenerator` + `BriefwiseApplication`; relay scheduler off in `job`
- [x] Neon project (EU, Frankfurt, Postgres 16, direct endpoint: the advisory lock needs a session) + secrets
  `NEON_JDBC_URL`, `NEON_DB_USER`, `NEON_DB_PASSWORD`, `ANTHROPIC_API_KEY`, `FINNHUB_API_KEY` (2026-11-07). First local
  `cloud,job` `news-ingest` against Neon (backfill, `max-duration` 40m): 9 tickers, 825 inserted, 801 `CLASSIFIED`,
  24 `INVALID_OUTPUT` (2.9%), 3 summaries, 0.080 USD, 33 min (drain ~30 min, ~1.9 s per item, one consumer), exit 0
- Variable `PIPELINE_ENABLED=true`: moved to the M6 backlog at M2 close-out (2026-12-13). The condition is met (the
  `workflow_dispatch` runs of 2026-11-07 passed); turning the weekday schedule on is your call, not yet
- [x] Load the price snapshot into Neon once (2026-11-07): one-off `cloud,job` run with
  `--briefwise.market.price-snapshot.import-on-startup=true` (45,180 rows, 2021-10-18..2026-10-16; Neon 18 MB)
- [x] Daily move shows its date: Portfolio and Dashboard print "as of <last close>" (2026-10-16 until M3 refreshes prices daily)
- [x] `.github/workflows/morning-pipeline.yml`: news ingest + classification, Kafka service container, gated by `PIPELINE_ENABLED` (first `workflow_dispatch` after merge to `master`)
- [x] Sweep of old `RECEIVED` items: Flyway V14 (`sweep_attempts`, `RETRIES_EXHAUSTED`, partial indexes); `NewsSweepService`; repository + Kafka ITs (DLT'd item swept)
- [x] Sweep and jobs follow-ups (found 2026-11-07) -> [ADR 0021](decisions/0021-job-run-limits-status-and-lock.md):
  provider-error window 96h; `sweep` step `FAILED` when at least half the picked items failed, `SKIPPED` on deferral,
  `TIMED_OUT` at the deadline; `max-duration` is the deadline of publish, drain, sweep and summaries (between items;
  ingest unbounded); `JobLock` (`PostgresJobLock`, advisory lock, `news-ingest` + `news-classify` share
  `news-pipeline`). DESIGN 7.1 wording fixed. Tests: `NewsSweepIT` (provider-error chain, multi-day budget deferral,
  deadline), `PostgresJobLockIT`, `JobServiceTest` (+8), `NewsSweepServiceTest` (+1), `PortfolioSummaryServiceTest` (+1)
- [x] After the first Neon runs, check `gaveUp` / `failed` / `stoppedOnDeferral` / `stoppedOnDeadline` in the runner
  output (ADR 0016 / 0021 thresholds) (checked 2026-12-13: both `workflow_dispatch` runs of 2026-11-07 `SUCCEEDED`,
  all four 0 / false; nothing new to classify after the local backfill)
- [x] `NewsFacade.classifyPending`, `consumerLag`; stopgap `NewsStartupIngest` removed (labelling README uses the admin endpoint)

### Slice 7 — Daily portfolio summary
- [x] Decide S1 model, trigger, `checkText` scope, selection, gate, patterns, disclaimer, limits, few-shot ->
  [ADR 0017](decisions/0017-daily-portfolio-summary.md) (Haiku 5.5, feature `news-summary`, effort `low`, 2048 tokens,
  0.05 USD/day; `summarize` step after the sweep, GET only reads; deterministic advice-phrasing rules, one re-ask,
  template fallback; HIGH+MEDIUM, 24 h, by relevance then weight, cap 15; no few-shot)
- [x] `compliance`: `RuleId`, `Violation`, `ComplianceResult`, `Passage`, `TextRules`, `Disclaimer`;
  `TextCheckService` behind port `TextCheck`; `ComplianceFacade.checkText(TextCheckRequest)`, `disclaimer()`;
  `TextRulesTest` (true and false positives), `ComplianceFacadeIT` (+2)
- [x] Flyway V15: `news_portfolio_summaries` (portfolio + UTC date unique, points/violations JSONB, `is_fallback`,
  model, `prompt_version`, disclaimer; empty = no points), selection indexes; `FlywayBaselineIT` 14 -> 15
- [x] Selection: port `PortfolioHoldings` + `FacadePortfolioHoldings`; `NewsRepository.findClassified` (JDBC,
  affected tickers aggregated); `ClassifiedNews`, `RelevantNews`, `SelectionPolicy`; `RelevantNewsService`;
  `NewsFacade.getRelevantNews`; repository IT (affected flag, window, relevance, limit)
- [x] Summary: `PortfolioSummary`, `SummaryPoint`, `SummaryDraft`, `SummarizerResult`, `RegenerationGate`,
  `SummaryComposer` (citations, template); ports `NewsSummarizer`, `SummaryCompliance`, `SummaryRepository`,
  `PortfolioSummaries`, `RelevantNewsQuery`; `PortfolioSummaryService`; `NewsFacade.summarizeForPortfolio`,
  `summarizePortfolios`, `getLatestSummary` (`aiGenerated`, `fallback`, `empty`, disclaimer)
- [x] LLM adapter via the `llm-adapter` skill: `prompts/news-summary/` (v1 + hash guard), `SummaryAnswer`,
  `LlmNewsSummarizer`, `NoChatModelNewsSummarizer`, `NewsSummaryProperties`, `NewsSummaryConfig`;
  `briefwise.news.selection.*`, `briefwise.news.summary.*`, `daily-budget-usd.news-summary`
- [x] `jobs`: `summarize` step after the sweep (SKIPPED on timeout or deferral); `JobServiceTest` (+2),
  `JobsFacadeIT`
- [x] `GET /api/portfolios/{id}/news/relevant`, `/news/summary`; `docs/api.http` (200, 404, 400); OpenAPI + UI types
  regenerated
- [x] Tests: `SelectionPolicyTest`, `RegenerationGateTest`, `SummaryComposerTest`, `RelevantNewsServiceTest`,
  `PortfolioSummaryServiceTest`, `NewsSummaryPromptTest`, `SummaryAnswerTest`, `LlmNewsSummarizerIT` (WireMock),
  `ReplayNewsSummaryIT`, `SummaryRepositoryAdapterIT`, `NewsSummaryFacadeIT`, `PortfolioNewsControllerIT`;
  DESIGN 6.2, 6.3, 7.1, 13.7 updated
- [x] Recording run for `news-summary` (with the slice 5 run, 2026-11-07: 3 summaries, 0 violations, no fallback)
- [x] Summary follow-ups (1) and (2) (2026-11-07): a draft rejected by compliance that ends in the template is flagged
  in the generation log too (`Drafted.generationId`, port `GenerationAudit`, `AiopsFacade.markFallback`, which also
  clears the replay key); `generatedAt` is the selection time. Tests: `PortfolioSummaryServiceTest` (+5),
  `AiopsFacadeIT` (+1), `LlmNewsSummarizerIT`
- [x] Slice 10: `model` / `promptVersion` of the summary response are nullable, but the generated TS types say
  `string`; mark them nullable in the spec (or handle `null` in the UI)

### Slice 8 — Classification eval
- [x] Decide E1, E2, golden-set publication, matrix -> [ADR 0018](decisions/0018-classification-eval.md) (all three
  labels reported on all + random rows, only sentiment macro F1 gated at -3 pp vs `baseline.json`; Java batch runner
  reusing the production prompt; golden set committed only gpg-encrypted; first run Haiku 5.5 as is)
- [x] Human spot-check of the 22 `ANALYST` relabels (14 golden accepted, 14/14; `evals/labelling/README.md`)
- [x] `evals/labelling/build_golden.py` -> `evals/sentiment_golden.csv` (258 golden rows, mojibake repaired, label and
  few-shot leakage checks); `evals/scripts/{encrypt,decrypt}-golden.sh`; export command fixed for UTF-8
- [x] Encrypt and commit `evals/sentiment_golden.csv.gpg` (round trip checked; secret `EVAL_DATA_PASSPHRASE` set 2026-11-07)
- [x] Domain: `GoldenCase`, `EvalLabels`, `EvalPrediction`, `ConfusionMatrix`, `ClassMetrics`, `LabelScores`,
  `EvalScores`, `EvalReport`, `EvalBaseline`, `RegressionGate`, `BatchOutcome`, `EvalRun`; ports `GoldenSet`,
  `BatchClassifier`, `EvalReports`, `ClassificationEvals`; `ClassificationEvalService`; `NewsFacade.evaluateClassification`
- [x] `AnthropicBatchClassifier` (Message Batches via the SDK, same request shape as production, leakage + worst-case
  budget pre-flight, polling, per-result log and usage), `NoBatchClassifier`, `EvalBatchConfig`; `CsvGoldenSet`,
  `FileEvalReports` + `EvalMarkdown`; `PricingTier.BATCH` in aiops; budget `news-classification-eval` 0.50 USD/day
- [x] `jobs`: `news-classification-eval` (step `evaluate`, fails unless `PASSED`); `application-eval.yml`; `docs/api.http`
- [x] Tests: `LabelScoresTest`, `RegressionGateTest`, `EvalReportTest`, `ModelPriceTest` (+1),
  `ClassificationEvalServiceTest`, `CsvGoldenSetTest`, `FileEvalReportsTest`, `JobServiceTest` (+3);
  `AnthropicBatchClassifierIT` (WireMock), `NewsEvalFacadeIT`
- [x] `.github/workflows/evals.yml` (`workflow_dispatch` + `prompts/**`, `evals/**`; decrypt, run, PR comment, artifact)
- [x] First live run (2026-11-07, 0.0118 USD, throwaway DB): sentiment macro F1 0.785 (random 0.853), relevance
  0.676, event type 0.572, 5/258 unusable; committed as `baseline.json`
- [x] ADR: classification model choice from the eval (L2) -> [ADR 0020](decisions/0020-classification-model-from-first-eval.md) (Haiku 5.5 kept)
- [x] Skill `new-eval-case`
- [x] Eval follow-ups (1) and (3) (found 2026-11-07): a batch past `max-wait` is cancelled, then after
  `cancel-wait` (5m) its finished, billed requests are recorded in the generation log and `ai_daily_usage`; still
  `INCOMPLETE`, not scored (`AnthropicBatchClassifierIT` +1). `evals.yml` runs only on
  `prompts/news-classification/**`, `evals/sentiment_golden.csv.gpg`, `evals/scripts/**`; timeout 80 min

### Slice 9 — UI: News
- [x] Feed source: new `GET /api/news` (all visible statuses, optional portfolio filter) instead of the per-portfolio
  `relevant` list, which never contains `UNCLASSIFIED` items: `NewsFeedItem`, port `NewsFeed`, `NewsFeedService`,
  `NewsRepository.findFeed` (JDBC), `NewsFacade.getNewsFeed`, `NewsController`; `NewsFeedItemTest`,
  `NewsFeedServiceTest`, `NewsRepositoryAdapterIT` (+2), `NewsControllerIT`; `docs/api.http`
- [x] react-router 8.5.1 (ADR 0007 named 8.4.0; 8.5.1 current, declarative mode); router + nav in `AppShell`
- [x] `AiMarker` component (all ADR 0007 states) + Vitest
- [x] News feed: sentiment icon + label, relevance, event type, expandable rationale, `UNCLASSIFIED` (with reason),
  `RECEIVED`, headline + link only (http(s) only, `safeHref`); loading / empty / error; portfolio filter in the URL
- [x] "Run news now" button -> admin endpoint; step list, SKIPPED messages, 429 state
- [x] Budget state for "Run news now" (2026-11-07): shown when a step is `SKIPPED` with a budget message (the
  endpoint answers 200); the 429 branch is kept for a future endpoint. Admin runs skip `summarize` (no drain). Vitest
  +2, `JobServiceTest`

### Slice 10 — UI: Portfolio v0 and Dashboard v0
- [x] Portfolio daily move: `GET /api/portfolios/{id}/daily-move` (weight x daily change per priced position, summed;
  unpriced positions listed with the covered weight): `PortfolioDailyMove`, `InstrumentMove`, port `InstrumentMoves`
  + `FacadeInstrumentMoves` (market facade), `PortfolioFacade.getDailyMove`; `PortfolioDailyMoveTest`,
  `PortfolioQueryServiceTest` (+2), `PortfolioControllerIT` (+3)
- [x] Portfolio v0: positions, daily move, daily AI summary with AI marker, numbered sources, disclaimer, violations,
  template / empty / "no summary yet" states
- [x] Dashboard v0: portfolio tiles (daily performance, relevant news count)
- [x] Summary `model` / `promptVersion` nullable in the spec (`@Schema(types = {"string", "null"})`); OpenAPI spec +
  generated types updated; `ui-verify` green

## M2 (F3) — Research: cited Q&A over SEC filings and news

Goal: the RM asks "why is X down?" and gets a streamed answer built only from supplied passages (SEC filings, classified
news, the market move), every claim with a citation, "I don't know" when the sources do not support an answer
([DESIGN 5](DESIGN.md#5-features-and-milestones), [7.3](DESIGN.md#73-qa-with-citations-m2)). Concepts: embeddings,
pgvector + HNSW, cosine similarity, chunking, vector baseline -> hybrid, metadata filtering, query rewriting,
reranking, hallucination control, SSE streaming, RAG eval. Branch `feat/m2-research` from `master` once M1 is merged.
One slice per session, in this order; each ends with `./mvnw verify` green. Within a slice, run only the tests the
step touches (plus `ArchitectureTest`, e.g. `-Dtest=... -Dit.test=...`); the full `./mvnw verify` runs once, at the end
of the slice (session wrap-up), to save time. Decision IDs below are new to M2 and are
settled at the start of the slice that lists them (ADR via `adr`). Filing ingest is on demand (local, Ollama
embeddings), not part of the morning pipeline ([7.3](DESIGN.md#73-qa-with-citations-m2)).

### Slice 1 — M1 carry-overs: eval comparability, classification prompt v2
- [x] Eval follow-up (2) -> [ADR 0022](decisions/0022-eval-baseline-comparability.md): only the golden set blocks
  (model / prompt differences are what a run measures: compared and named). `GoldenSetFingerprint` (cases + SHA-256
  over the parsed cases); `EvalBaseline` gains `cases`, `goldenSha256`; `EvalReport.goldenSha256` / `asBaseline()`;
  gate verdicts `NOT_COMPARABLE` (fails) and `BASELINE_ACCEPTED` (property `briefwise.news.eval.accept-new-baseline`,
  `evals.yml` dispatch input `accept_new_baseline`; cannot hide a regression); `baseline.json` backfilled by hand
  (no model call). `GoldenSetFingerprintTest`, `RegressionGateTest` (+6), `EvalReportTest` (+1),
  `ClassificationEvalServiceTest` (+2), `FileEvalReportsTest` (+2), `NewsEvalFacadeIT` (+1)
- [x] Decide P1 prompt v2 scope -> [ADR 0023](decisions/0023-classification-prompt-v2-scope.md): (1) empty
  `affectedTickers` allowed only with relevance `LOW` (prompt + `ClassificationAnswer` check, schema unchanged);
  (2) narrower `PRODUCT` definition + one synthetic `OTHER` few-shot naming a product; one `v2` with both
- [x] `prompts/news-classification/` v2 (ADR 0023): narrower `PRODUCT` / wider `OTHER`, empty `affectedTickers` only
  for `LOW`, one synthetic gift-guide example (`OTHER`, `LOW`, `[]`); version + SHA-256 bumped, schema unchanged.
  `ClassificationAnswer` accepts `[]` only with `LOW`; `NewsRepositoryAdapter` skips `markAffected` for `[]` (an empty
  `IN ()` is invalid SQL). `ClassificationAnswerTest` (+2), `LlmNewsClassifierIT` (+2, fixture
  `classification-empty-tickers-low.json`), `NewsRepositoryAdapterIT` (+1)
- [x] Re-record the classification replay fixtures for v2 (2026-11-14, 0.0022 USD, throwaway DB): 11 synthetic items
  (new item 11, passing mention -> `LOW`/`OTHER`/no ticker); v2 moved item 7 to `MEDIUM` and item 10 to `LOW` with
  no ticker, so the 3 summaries were re-recorded too (job runner: admin runs skip `summarize`; README step 6
  updated). Cache: 2,343 tokens written once, read by the other 10. `classification-recorded.json` replaced
  (`LlmNewsClassifierIT` figures)
- [x] Eval run on v2 (2026-11-14, local `job,eval`, throwaway DB, 0.0119 USD) -> [ADR 0024](decisions/0024-classification-prompt-v2-eval-result.md):
  gate passed, sentiment macro F1 0.809 vs 0.785 (+2.4 pp), event type 0.584 (+1.3), relevance 0.657 (-2.0),
  unusable 5 -> 1; accepted as the new `baseline.json`

### Slice 2 — Filing source and ETL (no embeddings)
- [x] Decide G1 corpus -> [ADR 0025](decisions/0025-filing-corpus.md): held stocks only (9 today, from the
  portfolios at run time), latest 10-K + 10-Qs since + 8-Ks of the last 12 months (no `/A`); 10-K Items 1, 1A, 7, 7A,
  10-Q Part I Item 2 + Part II Item 1A, 8-K Items 2.02 / 7.01 / 8.01 + EX-99.1; TOC skipped, tables as `cell | cell`
  rows; ETFs skipped, non-EDGAR (EU / Swiss) issuers out; about 5 MB of text
- [x] Decide G2 source -> [ADR 0026](decisions/0026-filing-source-snapshot-and-cik.md): live EDGAR + committed text
  snapshot `data/filings/{TICKER}/{accession}.json` (`briefwise.research.filings.source: edgar|snapshot`), `cik` column
  on `instruments` via `MarketFacade` (V17), local ingest (Neon in slice 3), in-adapter throttle (150 ms gap), re-ingest
  by accession + content SHA-256
- [x] Check current SEC EDGAR fair-access rules (2026-11-15; sec.gov pages last reviewed 2025-04): max 10 req/s,
  declared `User-Agent` ("Name contact@email"), no key, excess -> IP block (no status documented, 403 in practice);
  `data.sec.gov/submissions/CIK##########.json`, `filings.recent` columns confirmed on AAPL (`accessionNumber`,
  `filingDate`, `reportDate`, `form`, `primaryDocument`, `items` comma-separated), at least 1 year / 1,000 rows (older
  pages in `filings.files`, not read); documents under `/Archives/edgar/data/{cik}/{accession no dashes}/`, the
  EX-99.1 named in the Type column of `{accession}-index.htm`; `SEC_USER_AGENT` in `.env.example`
- [x] Dependency: `org.jsoup:jsoup:1.24.1` (approved 2026-11-15, latest in Maven Central `maven-metadata.xml`;
  no transitive deps), used only in `research/infrastructure/edgar/`. Rejected: Spring AI `JsoupDocumentReader`
  (wraps jsoup, its `Document` does not help with sections), Tika (heavy), hand-rolled (fragile on inline XBRL)
- [x] Flyway V17 `instruments.cik` (nullable, unique, 10-digit check, NULL for ETFs) + seed for the 30 stocks (from
  `company_tickers.json`, 2026-11-14; XOM now maps to 2115436 "ExxonMobil Holdings Corp", older filings may be under
  34088: check at the first ingest); `InstrumentView` CIK as `Optional`; `MarketFacadeIT` (+1), `FlywayBaselineIT` (+1)
- [x] `research` domain via `new-bounded-context` (facade exists): `Cik`, `AccessionNo`, `FilingType`, `FilingRef`,
  `FetchedFiling`, `Filing`, `FilingSection`, `Screening`, `ScreenedSection`, `Company`, `ContentHash`,
  `FilingSelectionPolicy`, `SectionPolicy`, `SectionExtractor` (pure; TOC dropped by "longest body wins", 10-Q items
  part-qualified); ports `FilingSource`, `FilingSnapshotWriter`, `FilingRepository`, `Companies`,
  `UntrustedContentScreen`. `IdentifiersTest`, `ContentHashTest`, `SectionPolicyTest`, `FilingSelectionPolicyTest`,
  `SectionExtractorTest` (synthetic text; real fixtures in the EDGAR step)
- [x] Flyway V18 `research_filings` (accession unique, ticker, CIK, form, filed_at, period, primary document, 8-K
  items, source URL, content hash, extractor version) + `research_filing_sections` (ordinal, item, title, text,
  `injection_suspected`, `matched_rules`; one per item; cascade on delete); JDBC `FilingRepositoryAdapter`
  (`findContentSha256`, `findByAccession`, `insert`, `replace` keeping the filing id); `FilingRepositoryAdapterIT`
  (4), `FlywayBaselineIT` (18 migrations)
- [x] EDGAR adapter `research/infrastructure/edgar/`: `EdgarFilingSource` (`RestClient`, `User-Agent` from
  `SEC_USER_AGENT`, blank fails before any request; `RetryTemplate` on 429/5xx/I/O per ADR 0005; 403 = config error,
  not retried; 404 -> `FilingNotFoundException`; active with `briefwise.research.filings.source=edgar`, default
  `snapshot`), `EdgarThrottle` (150 ms gap before every attempt), `HtmlText` (jsoup: block per line, `cell | cell`
  rows, `ix:header` / `display:none` / script dropped, SGML `<DOCUMENT>` wrapper of archive exhibits skipped),
  `EdgarProperties`; `extractorVersion` = `html-1/sections-1`. Real AAPL fixtures (2026-11-15, trimmed by script to
  ~230 KB: 10-K, 10-Q, earnings 8-K + index + EX-99.1, 8.01 8-K without EX-99.1 + index, 8-row submissions).
  `EdgarFilingSourceTest` (15), `HtmlTextTest` (6), `EdgarThrottleTest` (4). Seen on the full filings: page footers
  (`Apple Inc. | 2026 Form 10-K | 12`) stay inside section text -> next step
- [x] Section extraction checked on live EDGAR for all 9 held stocks (latest 10-K, 10-Q, earnings 8-K; probe not
  committed) -> `SectionExtractor` v2 (ADR 0025 update): running page headers dropped and no boundary (heading
  shape repeated >= 3 times verbatim; a running `PART` still sets the 10-Q part), bare page numbers,
  `Table of Contents` links (all cells), footers (same text before a rising page number), title cut after `AND` /
  `OF` / ... takes the next line. MSFT 10-K 1 / 1A / 7: 5.0K / 5.9K / 4.8K -> 41K / 81K / 51K; JPM 1A 5.2K -> 112K.
  Accepted gap: JPM / XOM MD&A outside any Item heading (Item 7 is a pointer); XOM ingests its new CIK only (no
  10-K before ~2027-02). `SectionExtractorTest` (+10) incl. real `HtmlText` excerpts (MSFT 10-K / 10-Q, JPM 10-K,
  XOM 10-Q in `test/resources/research/`); `extractorVersion` now `html-1/sections-2`
- [x] Snapshot (ADR 0026) in `research/infrastructure/snapshot/`: `data/filings/{TICKER}/{accession}.json`
  (`formatVersion` 1, listing + provenance + sections, items sorted, pretty LF JSON, atomic write);
  `JsonFilingSnapshotWriter` (source `edgar`), `NoOpFilingSnapshotWriter` + `SnapshotFilingSource` (source `snapshot`,
  the default; `list` scans by CIK, missing directory -> empty + warning; `fetch` checks `contentSha256`, an edited
  file fails); `briefwise.research.filings.snapshot-dir` (`../data/filings`). Stale files kept, the selection policy
  filters (decided 2026-11-15; pruning with M6 retention). `FilingSnapshotRoundTripTest` (7)
- [x] Ingest (order changed 2026-11-15: ingest path before the live run, which needs it and reports screening hits):
  `FilingIngestService` behind port `FilingIngest`; `ResearchFacade.ingestFiling(ticker, accessionNo)`,
  `ingestFilings(ticker)` (selection policy, `briefwise.research.ingest.lookback-days: 365`), `ingestHeld()` (funds
  skipped). Per filing: fetch, snapshot write, same content hash -> `UNCHANGED` (stored screening kept), else every
  section screened by `ComplianceFacade.screenUntrustedContent` (source `filing`, title + text, content id = section
  id; suspected stored with its rules, excluded from retrieval in slice 3) -> `INSERTED` / `REPLACED`. A failing filing
  or listing is reported and the run goes on (decided 2026-11-15); `IllegalStateException` (403, edited snapshot)
  stops it. Adapters `FacadeCompanies` (market + portfolio), `FacadeUntrustedContentScreen`. Fixed on the way: V18
  `extractor_version` `VARCHAR(16)` too short for `html-1/sections-2` -> 64 (V18 edited in place, never merged;
  decided 2026-11-15). `FilingIngestServiceTest` (10), `ResearchFacadeIT` (3, synthetic AAPL 10-K + 8-K with an
  injection phrase in `test/resources/research/snapshot/`), `FilingRepositoryAdapterIT` on real version strings
- [x] Job `filing-ingest` in `JobName` (own lock group `filing-ingest`; admin endpoint + runner, no cron, not in the
  morning pipeline): port `FilingPipeline`, `FacadeFilingPipeline` -> `ResearchFacade.ingestHeld`; one step
  `ingest-filings` (counts, `attempted`, `failed`, `failedFilings`), `FAILED` when at least half of the attempted
  filings and listings failed or on a thrown error, no deadline (like news ingest, ADR 0021);
  `briefwise.jobs.filing-ingest.enabled`. `JobServiceTest` (+3), `JobModelTest` (+2 asserts), `AdminJobControllerIT`
  (+1, test snapshot); `docs/api.http` entry (404 / 400 cases shared with the other jobs)
- [x] First local ingest from live EDGAR (2026-11-15, `local` DB, job runner with `source=edgar`): 9 companies (AGG,
  SPY skipped), 110 filings (8 10-K, 18 10-Q, 84 8-K), 204 sections, 3.97 M characters, 0 suspected, 0 failed;
  `data/filings/` 3.9 MB in 110 files committed, tables 2.3 MB; about 2 min live, 9 s from the snapshot (all
  `UNCHANGED`). Found and fixed: filing-agent 8-Ks write `Item&#8201;8.01` (thin space), 10 had 0 sections ->
  `HtmlText` v2 (every `\p{Zs}` a plain space, 23 filings `REPLACED`); same hash from a newer extractor now records
  the new `extractor_version` / source URL (`updateProvenance`, decided 2026-11-15, ADR 0026 update). Checked, as
  designed: JNJ / XOM 10-Qs have no Part II Item 1A (1 section each); XOM has no 10-K under its new CIK yet

### Slice 3 — Chunking, embeddings, vector store
- [x] Decide C1 chunking -> [ADR 0027](decisions/0027-filing-chunking.md): section-bounded recursive split
  (paragraph -> sentence -> hard cut, table rows never cut), 512 tokens incl. header, ~64 overlap of whole sentences,
  tail < 100 merged back, short sections one chunk; jtokkit `cl100k_base` declared explicitly (approved 2026-11-15,
  behind port `TokenCounter`); static metadata header at embed time only; `chunker_version` with parameters
  (corpus measured: 204 sections, median 3.4 K / max 159 K characters, ~2,300 chunks)
- [x] Decide V1 embedding model -> [ADR 0028](decisions/0028-embedding-model.md): Ollama `nomic-embed-text` v1.5,
  768 dims, prefixes `search_document: ` / `search_query: ` in `application.yml`, `truncate: false` (Ollama default
  truncates silently), `prompt_eval_count` checked against jtokkit; ingest embeddings as job-step metrics, query
  embeddings per call in `ai_generation_log`; `embeddinggemma-2` and `qwen3-embedding:0.6b` compared in slice 4
  (512-limit models rejected: mxbai, nomic v2 MoE, granite)
- [x] Decide V2 embeddings without Ollama -> [ADR 0029](decisions/0029-embeddings-without-ollama.md): test-only
  feature-hashing `EmbeddingPort` for ITs (adapter on WireMock); query embeddings record + replay
  (`evals/replay/embeddings/*.jsonl`, key SHA-256 model + prefix + normalised query, provider `ollama | replay`);
  document vectors as a committed snapshot `data/embeddings/{model}/` (`vectors.f32` + `index.json`, matched by chunk
  text hash, loads Neon / demo / CI eval); `cloud` runs locally, so live Ollama
- [x] Decide V3 vector storage -> [ADR 0030](decisions/0030-vector-storage.md): own table `research_chunks` + JDBC
  (no `PgVectorStore`), `vector(768)`, HNSW `vector_cosine_ops` m 16 / ef_construction 64, per query `SET LOCAL
  hnsw.ef_search = 100` + `iterative_scan = strict_order` (post-filtering would drop results), cosine `<=>`, filter on
  `embedding_model` always; text `?::vector` binding (no dependency); Neon PG16 has pgvector 0.8.0 -> `REINDEX` after
  a snapshot load; ANN recall vs exact measured in slice 4
- [x] Dependencies: `com.knuddels:jtokkit` 1.1.0 declared explicitly (approved 2026-11-15, ADR 0027; latest on
  Maven Central and the version Spring AI 2.0.2 brings); existing Ollama starter, but the adapter builds its own
  `OllamaApi` + `OllamaEmbeddingModel` (own timeouts; Spring AI's shared Ollama client has none), so
  `spring.ai.model.embedding` stays `none`; model `nomic-embed-text:v1.5` and prefixes under
  `briefwise.research.embedding`; no `com.pgvector:pgvector` (text `?::vector`, ADR 0030), no vector-store starter
- [x] Domain `FilingChunk`, `ChunkHeader`, `ChunkingPolicy`, `Chunker` (pure; section boundaries, size, overlap,
  table rows, tail merge) + `ChunkerTest` (10), `ChunkHeaderTest`; ports `TokenCounter` (jtokkit adapter),
  `DocumentEmbedder` (per filing, batches, metrics; named so because the snapshot implementation needs the chunk
  position, ADR 0029's `EmbeddingPort`), `ChunkRepository`, `VectorSnapshotWriter`; `OllamaDocumentEmbedder`
  (timeouts, batch 16, retry on 5xx / I/O / timeout, 400 not retried, budget gate + `checkAndRecordUsage` per batch,
  `prompt_eval_count` vs jtokkit warning); `OllamaDocumentEmbedderTest` on WireMock (valid, batches, wrong
  dimension, 5xx retried, timeout, 400)
- [x] Flyway V19 `research_chunks` (ADR 0030 columns, FKs to section and filing with cascade), HNSW index; no B-tree
  on `embedding_model` ([ADR 0031](decisions/0031-no-btree-index-on-embedding-model.md): one value; the planner
  preferred it to HNSW in the IT); `FlywayBaselineIT` (19)
- [x] Sections with `injection_suspected` are neither chunked nor embedded, so retrieval can never return them
  (ADR 0013; found missing 2026-11-15); `ResearchFacadeIT` with the suspected test-snapshot 8-K
- [x] `ingestFiling` / `ingestFilings` / `ingestHeld` chunk + embed (`FilingChunkService`; new or replaced filings
  always, unchanged ones only if chunks are missing or of another chunker version / model); metrics per ADR 0028 in
  the views and the job result (chunks, re-chunked filings, model tokens, batches, ms); `ChunkRepositoryAdapterIT`
  (replace, count, exact round trip, cascade, HNSW per `EXPLAIN`, `ef_search` + `iterative_scan` settings),
  `FilingIngestServiceTest` (+5), `ResearchFacadeIT` (+2)
- [x] Vector snapshot (ADR 0029): writer after any re-chunking run with `source: ollama` (whole DB, fixed order) and
  loader (`source: snapshot`, the default; lazy; position + text hash, mismatch / unknown chunk / other header / edited
  bytes fail); model dir `nomic-embed-text_v1.5` (no `:` in file names); `VectorSnapshotRoundTripTest` (5),
  `PgVectorTextTest`; `.gitattributes` `*.f32 binary`; README local setup with the model pull
- [x] First local ingest of the G1 corpus (2026-11-15): 110 filings, 204 sections, 2,295 chunks, 1.0 M model tokens,
  74 min on CPU, `research_chunks` 22 MB (numbers in PROGRESS); vector snapshot written (7.05 MB) and reloaded
  without a model
- [x] Vector snapshot committed (`85c4741`); Neon loaded from the snapshots per G2 (2026-11-15, `cloud,job`
  `filing-ingest`, `source=snapshot`): V17-V19 applied, 110 filings, 2,295 chunks, 0 model calls, 67 s; `REINDEX`
  done; Neon 47 MB. Neon reports pgvector **0.8.6** on this project, not 0.8.0 as ADR 0030 assumed -> no routine
  `REINDEX` any more ([ADR 0033](decisions/0033-neon-pgvector-086-no-routine-reindex.md))
- [x] D1 revisit (Domain Questions Log 2026-10-23) -> [ADR 0032](decisions/0032-news-dedup-stays-trigram.md): 31
  labelled duplicate pairs vs 4,155 distinct pairs, headline trigram vs nomic cosine
  (`evals/labelling/d1_embedding_similarity.py`); no clean embedding threshold, and no model in the scheduled job ->
  trigram 0.6 stays; same-event grouping moves to the M4 brief

### Slice 4 — RAG golden set and vector retrieval baseline
- [x] Decide RE1 golden set -> [ADR 0034](decisions/0034-rag-golden-set.md): ~45 filing-only cases (~32 answerable,
  ~6 multi-ticker, ~7 unanswerable); RM phrasing, no 4-word run copied from the anchor span (test); anchors
  accession + item + verbatim span (1–3, any counts; unresolved anchor fails the run); Claude-drafted before any
  search code, ~15 reviewed by you (agreement recorded); committed plain
- [x] Decide RE2 retrieval metrics and gate -> [ADR 0035](decisions/0035-retrieval-metrics-and-gate.md): recall@5
  gated (filtered by case tickers), hit@5 / MRR / nDCG@10 / ANN recall@5 / unanswerable top-1 similarity reported;
  both modes (unfiltered, filtered); comparable on golden set only (ADR 0022 rule); gate >= baseline (1e-9);
  `rag-eval.yml` on path-filtered PRs + `workflow_dispatch`
- [x] Query embeddings (ADR 0028/0029, missing from this list until 2026-11-28): `query-prefix`, `provider:
  ollama | replay` (`hashing` in tests), port `QueryEmbedder`; `OllamaQueryEmbedder` (shared `OllamaEmbeddingClients`,
  budget feature `research-query`, one generation-log row per call); `ReplayQueryEmbedder` (no budget, no log row) +
  `JsonlQueryEmbeddingFixtures` (`evals/replay/embeddings/{model}.jsonl`, key recomputed per line); job
  `record-query-embeddings` (lock group `research-eval`; embeds only unrecorded questions). `QueryEmbeddingKeyTest`,
  `OllamaQueryEmbedderTest` (5, WireMock), `ReplayQueryEmbedderTest` (7), `QueryRecordingServiceTest`,
  `JsonRagGoldenSetTest`, `JobServiceTest` (+1), `JobModelTest`; the recording run itself is in the first-run step
- [x] ANN recall (ADR 0030, missing until 2026-11-28): eval reports HNSW vs exact top-5; >= 0.95 or revisit
  (first run: 1.000, no revisit)
- [x] `evals/rag_golden.json` (45 cases, 15/15 reviewed) + `evals/labelling/` provenance README; `RagGoldenSetTest`
  (span rules, no copied wording) on every build; `AnchorResolver` (anchor -> chunk ids at eval time, one shared
  normalisation; an unresolved anchor fails the run) + `AnchorResolverTest`
- [x] `ResearchFacade.searchFilings(FilingSearchRequest)` (facade record, so other contexts need no research domain
  types): `SearchQuery` (text <= 1,000 chars, tickers, forms, filed-from, topK 1..20), `SearchHit` (provenance,
  cosine similarity, rank), `SearchMode` `ANN | EXACT` (exact only for the eval's ANN recall); ports `FilingSearch`
  (service: embed, then search the embedder's model) and `ChunkSearch` (`JdbcChunkSearch`: inner HNSW-shaped query
  with `ef_search` 100 + `strict_order`, outer join for accession / item, ties by chunk id). `SearchQueryTest`,
  `FilingSearchServiceTest`, `JdbcChunkSearchIT` (6: ranking + provenance, model filter, ticker / form / date filters,
  exact = ANN, tie order, HNSW plan; moved from `ChunkRepositoryAdapterIT`), `ResearchFacadeIT` (+1: clean passage
  found, suspected EX-99.1 never)
- [x] Retrieval eval runner (Java, no LLM, cost 0): `RetrievalEvalService` behind port `RetrievalEvals` (embed once,
  top 10 per mode, ANN + exact), `RetrievalMetrics` (recall@5, hit@5, MRR@10, nDCG@10, ANN recall@5),
  `RagGoldenFingerprint`, `RetrievalReport` / `RetrievalSummary` (incl. top-1 similarity answerable vs unanswerable),
  `RetrievalGate` (ADR 0022 verdicts, tolerance 1e-9); `ResearchFacade.evaluateRetrieval()`; job
  `research-retrieval-eval` (lock group `research-eval`); `FileRetrievalReports` + `RetrievalMarkdown` in
  `evals/results/research-retrieval/` (README with definitions). Tests: `RetrievalMetricsTest` (hand-computed),
  `AnchorResolverTest`, `RetrievalGateTest`, `RagGoldenFingerprintTest`, `RetrievalEvalServiceTest`,
  `FileRetrievalReportsTest`, `JobServiceTest` (+1), `ResearchFacadeIT` (+1, fixture, deterministic re-run `PASSED`)
- [x] First run (2026-11-28): 45 query vectors recorded (`evals/replay/embeddings/nomic-embed-text_v1.5.jsonl`);
  corpus pinned (`briefwise.research.ingest.as-of` 2026-11-15 in `eval`, after a fresh load drifted 110 -> 108
  filings); pooling of the 23 misses -> 12 extra anchors, anchors of one company are alternatives (ADR 0034 / 0035
  updates); two independent pinned loads identical to the local DB; `baseline.json` filtered recall@5 0.579, hit@5
  0.605, MRR@10 0.395, nDCG@10 0.438, ANN recall@5 1.000 (>= 0.95, no revisit); re-run `PASSED`
- [x] Local embedding model comparison (ADR 0028): re-embed into a throwaway DB with `embeddinggemma-2` and
  `qwen3-embedding:0.6b` (their prefixes per model card), recall@5 vs the nomic baseline, ingest time; a clear win
  -> new ADR switching the model. Partly done 2026-11-29: `request-dimensions` property (Matryoshka cut);
  embeddinggemma-2 filtered recall@5 0.618 vs 0.579, ingest 157 vs 74 min, net +1.5 cases (not clear). Left: qwen3
  (33/110 filings in `briefwise_cmp_qwen`, stopped for low memory), then the decision (ADR / ADR 0028 update,
  DESIGN 8 embedding row), drop the comparison databases. Moved to the backlog at the M2 wrap-up (2026-12-13):
  optional, multi-hour, and nomic stays until a clear win. Finished 2026-12-14: qwen3 recall@5 0.592, MRR@10 0.420,
  ingest several hours; no clear win -> keep nomic ([ADR 0041](decisions/0041-embedding-model-comparison-keep-nomic.md)),
  comparison databases dropped
- [x] CI `.github/workflows/rag-eval.yml` (ADR 0035; was planned for slice 9, the retrieval job comes now): PR path
  filter (research code, `application-eval.yml`, golden set, recordings, snapshots, the workflow) + `workflow_dispatch`
  (`accept_new_baseline`); pgvector service, build, `filing-ingest` then `research-retrieval-eval` from `app/` with
  `job,eval` (checked locally: starts with no API key and no Kafka); step summary, PR comment by hidden marker
  (`evals.yml` moved to the same scheme), artifact. First run on PR #37 `PASSED` (identical to local)
- [x] `GET /api/research/search?q=&ticker=&form=&filedFrom=&topK=` (`ResearchController`, facade only; ticker / form
  repeatable; debug / UI side panel); `ReplayMissException` -> 422 problem detail with `feature` in the shared
  `ApiExceptionHandler` (decided 2026-11-28: valid request, not servable in replay mode, never retried);
  `docs/api.http` research section (200, empty, 400, 422 note); `ResearchControllerIT` (3), `ApiExceptionHandlerTest`
  (+1); `docs/openapi.json` (+116 lines, additive) and `ui/src/api/schema.d.ts` regenerated; UI typecheck, lint,
  41 tests, build green
- [x] Update skill `new-eval-case` for the RAG golden set: case format, span and no-copy rules, alternatives per
  company, unanswerable cases, pooling, re-recording query embeddings, re-baselining, pinned `as-of`

### Slice 5 — Hybrid search
- [x] Decide H1 -> [ADR 0036](decisions/0036-hybrid-retrieval.md): Postgres full-text (`tsvector` `english`,
  `ts_rank_cd`, no IDF); Neon retired `pg_search` (2026-09-21) and its BM25 successor `lakebase_text` is Neon-only (not
  in the local / CI pgvector image); RRF k = 60; question -> OR of its stemmed lexemes; 50 candidates per side, all
  filters on both sides
- [x] Flyway V20: generated `search_text tsvector` (`to_tsvector('english', text)`) on `research_chunks` + GIN index
  (ingest and vector snapshots unchanged)
- [x] `HybridRanker` (pure RRF; ties: better single rank, then chunk id as text) + `HybridRankerTest` (5, incl.
  `SearchPolicy`); `SearchMode` now `VECTOR | KEYWORD | HYBRID`, the old `ANN | EXACT` renamed `VectorScan`;
  `briefwise.research.search.{mode, candidates, rrf-k}` -> `SearchPolicy`; port `ChunkSearch.nearest / keyword`
  (explicit limit; keyword hits carry cosine similarity too); `ChunkRetriever` shared by search and eval;
  `searchFilings` + `GET /api/research/search?mode=` (case-insensitive, unknown -> 400); `JdbcChunkSearchIT` (+4: OR
  match ranked by matched words + filters, stemmed word and number the vector side misses, stopword-only /
  tsquery-syntax questions, GIN plan), `FilingSearchServiceTest` (4), `ResearchFacadeIT` (hybrid never returns the
  suspected section; unknown mode), `ResearchControllerIT` (+1); OpenAPI (+1 optional param) and UI types regenerated
- [x] Retrieval eval for all three methods (gated: the configured one; `method` + `comparison` in `latest.json`, "All
  search methods" table in `latest.md`; a baseline without `method` = `VECTOR`). Result 2026-11-29 (filtered
  recall@5): vector 0.579, keyword 0.184, hybrid 0.303 -> vector stays the default, baseline unchanged; table in ADR
  0036 and `evals/results/research-retrieval/README.md`

### Slice 6 — Query rewriting and reranking
- [x] Decide Q1 -> [ADR 0037](decisions/0037-deterministic-query-rewriting.md): deterministic (no LLM, cost 0).
  - Tickers come from a config alias map; symbols of 3+ letters match in upper case.
  - Period phrases map to a filing-date window of two kinds: reporting (end + 1 .. end + 75 days) and event
    (start .. end + 7 days, capped at as-of).
  - The fiscal year-end comes from the latest stored 10-K's period of report.
  - Filters the caller set win. An empty narrowed search falls back to the original query.
  - The eval's as-of is 2026-11-29, set in config.
- [x] Decide RR1 -> ADR 0037: no reranker for now. Revisit at the slice 9 answer eval. Today only `aapl-01` and
  `jpm-03` have their anchor in ranks 6 to 10.
- [x] Domain:
  - `QueryRewriter`, `PeriodResolver`, `PeriodWindow`, `FiscalCalendar`, `CompanyAliases`, `RewrittenQuery`.
  - `SearchQuery.filedUntil` and `withFiled`.
  - `SearchPolicy.rewrite`.
  - Port `FiscalCalendars`, adapter `JdbcFiscalCalendars`.
- [x] Wiring:
  - `ChunkRetriever.rewrite / retrieve(RewrittenQuery)` with the fallback.
  - `FilingSearchService` rewrites as of today (`Clock`).
  - `briefwise.research.rewrite.{enabled, aliases}` and `briefwise.research.eval.as-of`.
  - `filed_at <=` on both search sides.
- [x] Tests:
  - `PeriodResolverTest` (42), `FiscalCalendarTest` (9), `CompanyAliasesTest` (16), `QueryRewriterTest` (4).
  - `SearchQueryTest` (+1), `FilingSearchServiceTest` (+3: rewrite, fallback, off), `RetrievalGateTest` (+1).
  - `FileRetrievalReportsTest` (+1), `RetrievalEvalServiceTest`.
  - `JdbcChunkSearchIT` (date upper bound on both sides), `JdbcFiscalCalendarsIT` (2).
  - `docs/api.http`: a rewritten search.
- [x] Retrieval eval with rewriting off and on, for every method:
  - `rewrite` added to `latest.json` and the baseline (a missing field means off); comparison keys such as
    `VECTOR+REWRITE`; a "Rewrite" column and a `rewritten` line per miss in `latest.md`.
  - Result 2026-11-29, vector filtered recall@5: 0.579 -> 0.632, MRR@10 0.395 -> 0.472, no case worse.
  - Adopted: rewriting on by default, new baseline `VECTOR+REWRITE`. Table in ADR 0037 and the eval README.

### Slice 7 — Cited answer (non-streaming)
- [x] Decide A1 answer model (Haiku 5.5 vs Sonnet 5.5; effort, `maxTokens`), feature `research-answer`, daily budget
  -> [ADR 0038](decisions/0038-research-cited-answer.md): Haiku 5.5, effort low, 2048, 0.05 USD/day
- [x] Decide A2 sources for "why is X down?": filing passages + classified news for the ticker (`NewsFacade`, last N
  days) + the daily move (`MarketFacade.getDailyMove`, `SourceType.MARKET_DATA`); max 5 passages in total
  ([DESIGN 12](DESIGN.md#12-non-functional-requirements)) or 5 filing passages + facts; order in the prompt (stable
  prefix first) -> ADR 0038: 5 filings + 3 news (7 days) + daily move
- [x] Decide A3 output shape and hallucination control: `claims[]` each with passage ids + a short verbatim quote;
  validator: cited ids subset of supplied ids, quote found in the passage (normalised), numbers in a claim found in
  its passages (deterministic, as DESIGN 10 number grounding); uncited / failing claims dropped; nothing left ->
  "I don't know"; one re-ask on invalid structure; `Confidence` derived how (retrieval scores, share of kept claims,
  model self-report) -> ADR 0038: as planned, confidence derived in code
- [x] Decide A4 compliance and audit: `compliance.checkText` on the answer (forecast questions such as "will it
  recover?" -> refusal, rule 8), disclaimer or not (RM-internal text), store Q&A in `research_answers` for audit and
  reload; budget check before the replay advisor (Domain Questions Log 2026-11-07, revisit here) -> ADR 0038: checked, stored (V21), no disclaimer, budget for live calls only
- [x] Prompt `prompts/research-answer/` via `llm-adapter`:
  - system rules: answer only from the passages, cite every claim, say "I don't know"; two synthetic few-shot
    examples;
  - sources in `<passage id=...>` blocks, news screened first;
  - pure domain: `ResearchAnswer`, `Claim`, `ClaimDraft`, `DroppedClaim`, `ResearchSources`, `ResearchSource`,
    `SourceContent`, `Grounding`, `AnswerValidator`, `ConfidencePolicy`;
  - tests: `AnswerValidatorTest` (fabricated id, quote not in passage, ungrounded number, all dropped),
    `GroundingTest`, `ConfidencePolicyTest`, `ResearchSourcesTest`, `ResearchAnswerTest`, `ResearchAnswerPromptTest`,
    `AnswerOutputTest`.
- [x] `ResearchFacade.ask(question, ticker?)` / `getAnswer(id)` via `ResearchAnswerService`: question gate -> search
  (rewritten, top 5) -> news + move when one company is known -> answer -> validate -> compliance -> store.
  - New pieces:
    - Flyway V21 `research_answers`;
    - ports `ResearchAnswers`, `AnswerCompliance`, `ResearchNews`, `DailyMoves`, plus `screenNews`;
    - `NewsFacade.getRecentNews` and `ComplianceFacade.checkQuestion` (`QuestionRules`);
    - `AiopsFacade.willReplay`, so the budget gate covers live calls only;
    - config `briefwise.research.answer.{news-window, confidence}` (0.781 / 0.684).
  - The generation log's `subject_id` is the answer id.
  - Tests: `ResearchAnswerServiceTest` (13), `ResearchAnswerFacadeIT` (4, WireMock live then replayed),
    `ResearchAnswerRepositoryAdapterIT`, `TickerNewsServiceTest`, `TickerNewsFacadeIT`, `QuestionRulesTest`.
- [x] `POST /api/research/answers` (JSON) + `GET /api/research/answers/{id}` (`ResearchAnswerController`).
  - Status codes: `UsageLimitExceededException` -> 429, `ReplayMissException` -> 422, new
    `FeatureUnavailableException` (no chat model) -> 503.
  - `docs/api.http` covers 200, refused, 404, 400 and notes the 429, 422 and 503.
  - `ResearchAnswerControllerIT` (5); OpenAPI and UI types regenerated.
- [x] Tests: `LlmResearchAnswererIT` (WireMock: valid, empty, malformed + re-ask, fabricated citation, timeout, 529,
  budget -> exception, record-then-replay), `ReplayResearchAnswerIT` (replayed without budget; miss -> exception)
- Recording run for `research-answer` -> `evals/replay/research-answer.jsonl`: moved to M6 (demo) by ADR 0040,
  2026-12-12; eval prompts hold filings only, so eval recordings would miss in the demo.
- [x] DESIGN 6.2 (`research` facade), 6.3 (`ResearchAnswer`, `Claim`, `ResearchSource`), 7.3 (as built), 13.7
  (research answer cost row) updated; ADR 0038 "as built" update

### Slice 8 — SSE streaming
- [x] Decide ST1: what streams. Progress events (`step`: rewriting, retrieving, n passages, answering, validating)
  + one final validated `answer` event, vs streaming answer tokens before validation (faster first token, but
  unvalidated text reaches the RM); event names and payloads (`step`, `answer`, `done`, `error` with correlation
  ID); `SseEmitter` (MVC) vs `Flux`; server timeout; client disconnect (cancel the LLM call or let it finish and
  store); errors after the stream started (budget is checked before, so 429 stays a plain response) -> ADR.
  Decided 2026-12-12 ([ADR 0039](decisions/0039-research-answer-sse-streaming.md)):
  - steps + one validated `answer`; events `started` {id}, `step`, then `answer` or `error`; no `done`;
  - pre-check before the stream (400 / 429 / 503 stay plain); later failures are `error` events;
  - a disconnect lets the answer finish and be stored;
  - `SseEmitter` on a virtual thread, 90 s timeout.
- [x] `POST /api/research/answers/stream` (`text/event-stream`), calls `ResearchFacade.ask` with a progress
  listener (port, no web types in `application/`); `X-Correlation-ID` echoed
  - Ports: `AnswerProgress`, plus `ResearchAnswers.checkCanAsk`. `ResearchAnswerer.ensureAvailable` and
    `QueryEmbedder.ensureAvailable` back the pre-check.
  - Domain: `AnswerStep`. Facade: `ask(AskRequest, AskProgress)` and `checkCanAsk`.
  - `ResearchStreamController` + `ResearchStreamProperties` (`briefwise.research.stream.timeout`).
  - The MDC correlation ID is copied to the worker thread.
- [x] Tests: `ResearchStreamControllerIT` (event order, final answer equals the stored one, error event, 429 before
  the stream); latency per step logged (DESIGN 12 target < 10 s)
  - `ResearchStreamControllerIT` (4): answered stream; refused (no steps); 429 / 400 before the stream; error event
    429 when the budget runs out between the first attempt and the re-ask.
  - `ResearchAnswerServiceTest` (+5); `AnswerStepTest`.
  - Every step is logged with ms since the start: cold JVM over WireMock, about 3.5 s in total, 3.3 s of it the
    model call.
- [x] `docs/api.http` stream request; OpenAPI note for the event payloads (schemas for the UI parser): `oneOf`
  `StreamStarted` / `StreamStep` / `ResearchAnswerResponse` / `StreamError` on `text/event-stream`; UI types
  regenerated
- [ ] Not covered by a test: the 90 s timeout (MockMvc does not run async timeouts) and a real client disconnect.
  Check both by hand against `local` once the Research UI exists (slice 10).

### Slice 9a — End-to-end RAG eval, offline (split 2026-12-12, ADR 0040)
- [x] Decide RE3 answer metrics and gate: citation correctness and "I don't know" accuracy (deterministic, from the
  validator), faithfulness (LLM judge vs claim-level quote check only), judge model; judge calibration on 30–50
  answers scored by you ([DESIGN 10](DESIGN.md#10-evaluation-strategy)); CI threshold; Batch API -> ADR.
  Decided 2026-12-12 ([ADR 0040](decisions/0040-research-answer-eval.md)):
  - code metrics plus a Sonnet 5.5 judge per kept claim;
  - floors fixed now, plus a 5 pp baseline drop;
  - judge floors gated only after kappa >= 0.6;
  - Batch API;
  - batch code shared;
  - demo recordings moved to M6.
- [x] Extract `shared.infrastructure.ai.AnthropicBatchRunner` (+ shared batch client, `briefwise.llm.batch.*`);
  `AnthropicBatchClassifier` uses it; `AnthropicBatchClassifierIT` stays green; RFC 4180 CSV moved to
  `shared.infrastructure.csv.Rfc4180`
- [x] Judge prompt `prompts/research-judge/` (system, synthetic few-shot, version guard); `JudgeOutput` record
- [x] Pure domain: per-case answer results, `AnswerEvalMetrics` (the ADR 0040 table), `AnswerEvalGate` (floors +
  baseline drop + comparability), `JudgeAgreement` (percent agreement, Cohen's kappa); unit tests hand-computed
- [x] Shared answer pipeline (`AnswerAssembly`): sources and validation/compliance reused by production and the eval (no duplicate)
- [x] Batch adapters (`EvalBatchTemplate`, no-model fallback refuses): answers (production prompt/schema, replay key recorded) and judge (Sonnet); WireMock ITs
  (succeeded, errored, malformed, over budget, cancelled: `AnswerEvalBatchIT`)
- [x] `AnswerEvalService` + job `research-answer-eval`; budget `research-answer-eval` 1.00 USD/day (worst-case
  judge estimate ~0.8; ADR 0040 updated); Sonnet price; reports `evals/results/research-answer/` (`latest.json`,
  `latest.md`, blind `latest-claims.csv` + `latest-judge.csv`; calibration read from `calibration/`)
- [x] Answer eval workflow (`workflow_dispatch` + `prompts/research-*/**`, `evals/rag_golden.json`), PR comment,
  artifact: a separate `rag-answer-eval.yml`, because `rag-eval.yml` cancels superseded runs and a batch is paid
- [x] DESIGN 10 (answer metrics and floors), 13.7 (cost row), 14 (workflow row) updated

### Slice 9b — End-to-end RAG eval, live
- [x] First live run (2026-12-12, local, throwaway pgvector loaded like CI; 0.147 USD): `NO_BASELINE`, all gated
  floors met; `baseline.json` from it
- [x] README section "RAG: vector vs keyword vs hybrid" (no reranker was built) + the answer eval results
- [x] Judge calibration: you label 30–50 claims from the blind sheet; agreement and kappa reported. If kappa >= 0.6
  the judge floors gate; otherwise revise the judge prompt (new version) and repeat (2026-12-13: all 96 labelled,
  agreement 0.948, kappa 0.710, judge v1 gates; `calibration/{labels,judge}.csv` committed)
- [x] Answer prompt: close the gap to the SUPPORTED floor (judge 0.875 < 0.90; the next answer eval fails on it).
  Claims overreach their quote (judge `PARTIAL`): tighten the prompt (new version), re-run, re-baseline
  (2026-12-13: v2 REGRESSED on answered 23/25; v3 PASSED, SUPPORTED 0.934, answered 24/25, new `baseline.json`;
  ADR 0040)
- Optional experiment (V1) skipped 2026-12-12 (your call); stays on the backlog
- [x] Skill for the retrieval / RAG pattern (e.g. `rag-retrieval`), now implemented once (`.claude/skills/rag-retrieval`,
  replaces the planned `rag-eval` in DESIGN 17)

### Slice 10 — UI: Research
- [x] Sources carry a nullable `url` (filing: EDGAR document from `research_filings.source_url` via `SearchHit`; news:
  article URL; move: null), stored in the answer's `sources` JSON (older answers read without it), never in the
  prompt; `SourceResponse.url`; OpenAPI + generated types; `JdbcChunkSearchIT`, `ResearchAnswerRepositoryAdapterIT`
- [x] SSE parser over `fetch` + `ReadableStream` (ADR 0007, POST, `X-Correlation-ID`) + Vitest (split chunks,
  multi-line data, `error` event, abort): `lib/sse.ts`, `apiStream`, `useResearchStream`
- [x] Research screen: question box, ticker filter, step progress, Stop (abort), answer with `AiMarker`, numbered
  citations; states: loading, empty, error (correlation ID), "I don't know", refused (rule), confidence, 429 budget,
  stream ended early, stopped
- [x] Citation side panel: filing / news / market source with the cited quote highlighted in the passage (text only,
  no HTML; `safeHref` for EDGAR and article links)
- [x] Entry points: "Why is X down today?" / "What moved X today?" from a Portfolio position and a News item
  (prefilled question and ticker, not submitted)
- [x] Vitest for citation mapping + highlight (pure); `ui-verify` green
- Moved to M5: the "suspected injection excluded" state needs the answer to record withheld sources first (decided
  2026-12-12)

## M3 (F4) — Risk: volatility and VaR forecasts, backtest, alerts

Target: **2027-01-17**, all 8 slices.

Quant decisions (horizon, GARCH spec, VaR method, alert thresholds) are Claude's in M3, recorded in ADRs. Ask the
maintainer only about the sentiment feature, paid runs and dependencies this file does not name.

Rules for the quant slices (the maintainer does not review the quant code line by line):
- Leakage tests come before any model result; one test leaks on purpose and must be caught.
- Every model is reported against the EWMA baseline; a simpler model that ties wins.
- Each quant slice ends with 5 sentences: what was measured and what it means for a Relationship Manager.

Goal: every morning each instrument has a volatility and VaR forecast from a model that beat a simple baseline in a
walk-forward backtest, every portfolio has a VaR, and the RM sees an alert when risk jumps
([DESIGN 5](DESIGN.md#5-features-and-milestones), [7.2](DESIGN.md#72-morning-pipeline-and-risk-batch-m3),
[10](DESIGN.md#10-evaluation-strategy)). Concepts: returns and realised volatility, feature engineering, leakage,
walk-forward validation, EWMA vs GARCH vs gradient boosting, QLIKE, VaR and its backtest (Kupiec, Christoffersen),
model registry (MLflow). Branch `feat/m3-risk` from `master`; merged through a PR (master is PR-only).
Work through the slices in order, each with its own green checks and commits. Java slices end with `./mvnw verify` green, quant slices with `quant-verify`
(`ruff` + `pytest`), UI slices with `ui-verify`; targeted tests per step, full verify at the end of the slice.
Decision IDs are new to M3 and settled at the start of the slice that lists them (ADR via `adr`). No LLM call in M3:
the cost is GitHub Actions minutes and Neon storage only. Python talks to Java only through tables Java owns
(`risk_forecasts`, CLAUDE.md); Python never changes the schema.

Known constraint: prices go back to 2021-10-18 (5 years), classified news only to 2026-10 (about 2 months). A
sentiment feature cannot be trained or backtested over 5 years; slice 4 decides how to treat it (see F3).

### Slice 1 — Portfolio data rules and daily prices (carry-overs)
- [x] Decide the portfolio rules due at the start of M3 (Domain Questions Log 2026-10-16, 2026-11-07) -> ADR:
  - W1 stored vs derived weight (quantity x latest price);
  - W2 weights-sum invariant (domain with tolerance, DB, none / cash remainder);
  - W3 daily-move rounding (per position vs total only; number grounding in M4);
  - W4 one policy for an unknown held instrument (fail-soft + warning vs fail-loud), before `risk` is a third consumer
- [x] Implement W1-W4 in `portfolio` / `market` + unit tests and the facade ITs they touch
- [x] Decide P2 price refresh in the pipeline (Domain Questions Log 2026-10-18) -> ADR: adjusted close rewrites history;
  upsert of a trailing window vs full reset; where it runs (quant writes the CSV, a Java job imports; Java owns
  `daily_prices`); what is committed (the snapshot stays pinned for CI / demo / evals, the pipeline refreshes Neon only)
- [x] `prices.py`: incremental mode (`--since`, trailing window) + tests; the Windows CA bundle workaround for Avast
  documented in `quant/README.md` (local only).
  Built differently: no incremental mode, the full history is downloaded and upserted (ADR 0043)
- [x] Java job `price-import` (`MarketFacade`): import with the P2 policy, idempotent; `JobName`, `JobService` step,
  `MarketFacadeIT` / `PriceSnapshotImportIT` cases (new days, changed adjusted close)
- [x] `morning-pipeline.yml` step 1: refresh prices (uv) -> `price-import` against Neon; still gated by `PIPELINE_ENABLED`

No AI in this slice.

### Slice 2 — Quant foundations: target, features, walk-forward harness, EWMA baseline
- [x] Decide (DESIGN 18 "forecast horizon") -> ADR:
  - H1 horizon 1 day vs 5 days (or both);
  - T1 realised-volatility target from close-only data (squared daily return, 5-day realised sum) and the vol unit
    (daily vs annualised, log vs simple returns);
  - V1 walk-forward scheme: expanding vs rolling window, refit frequency, first test date, embargo
- [x] Dependencies named and approved first (e.g. `numpy` explicitly, `scipy`); pinned in `pyproject.toml` / `uv.lock`
- [x] `quant/`: `returns.py` (log returns from `data/prices/`), `target.py`, `features.py` (lagged realised vol over
  several windows, absolute returns, market factor from SPY; every feature uses data up to t only),
  `walkforward.py` (splits, refit loop, predictions frame), `metrics.py` (MSE, QLIKE)
- [x] EWMA baseline (RiskMetrics lambda 0.94, the classic choice; lambda as a parameter)
- [x] Leakage tests: shuffling future rows never changes a past feature; a split never trains on its test dates
- [x] `quant-verify` green; results table for EWMA (MSE, QLIKE per instrument and pooled) in
  `evals/results/quant/` (written by a command, committed like the other evals)

### Slice 3 — GARCH(1,1) and VaR with backtests
- [x] Decide -> ADR:
  - G1 GARCH spec: GARCH(1,1) vs GJR (asymmetry), normal vs Student-t errors, mean model;
  - R1 VaR method: parametric from the vol forecast (normal / t) vs filtered historical simulation; level 95%
    (99% reported); per instrument;
  - B1 VaR backtest gate: Kupiec POF (right number of breaches), Christoffersen (breaches not clustered), p > 0.05
- [x] Dependency `arch` (GARCH estimation) named and approved first
- [x] `models/garch.py` in the walk-forward loop (refit per V1; convergence failures counted, EWMA fallback flagged)
- [x] `var.py` + `backtest.py` (breach series, Kupiec, Christoffersen) with hand-computed unit tests
- [x] Comparison EWMA vs GARCH: QLIKE / MSE and VaR backtests per instrument; DESIGN 10 gate "no worse than baseline"

### Slice 4 — LightGBM, sentiment and MLflow
- [ ] Decide -> ADR (F3, the sentiment feature, is still open):
  - M1 gradient boosting setup: target (log realised vol), features, hyperparameters fixed vs tuned inside each
    training window only;
  - F3 sentiment feature: news history is ~2 months, so (a) leave it out of the backtested model and report a
    short-window experiment, (b) a separate model on the recent window, (c) wait for history, (d) backfill: the
    Finnhub free tier has 1 year of company news, so classify older items now instead of waiting; plus leakage rule:
    only items published before the close of t.
    Estimate for (d), to confirm before any run: about 23,000 items a year (the 30-day ingest of 2026-10-23 stored
    1,908 for the 9 held companies) x 0.046 USD per 1,000 items (Batch price, ADR 0020) = about 1.1 USD; about 2.1 USD
    at standard price. Needs its own budget entry (`news-classification` is capped at 0.10 USD/day).
    Leakage risk of (d): the model may know from training what happened after an old news item, so its sentiment can
    carry future information; a backtest on backfilled labels would then look better than live use. Test or limit this
    (items after the model's training cutoff only, company names masked) before trusting a sentiment result;
  - S1 model selection rule: which model goes to production per instrument or overall (QLIKE vs EWMA, VaR backtest
    passed), tie-break by simplicity;
  - DESIGN 18 "MLflow storage for the daily pipeline": local file store during research; production model loading
    (refit in the job vs load an artifact)
- [x] Dependencies `lightgbm`, `scikit-learn`, `mlflow` named and approved first (`scikit-learn` not added: unused)
- [x] `models/lgbm.py` in the same walk-forward loop; MLflow runs (params, metrics, data hash, code version)
- [x] Three-way comparison EWMA / GARCH / LightGBM -> README section "Volatility: EWMA vs GARCH vs LightGBM"; the
  chosen model and the reason in the ADR (a simpler model that ties wins)

### Slice 5 — `risk_forecasts` and the quant batch
- [x] `flyway-migration`: `risk_forecasts` (instrument, as_of, horizon_days, predicted_vol, var_95, var_99,
  model_name, model_version, data_through, created_at; unique per instrument / as_of / horizon / model) and a
  `quant_runs` row per batch (model version, started / finished, rows, status) so Java can tell a stale batch
- [x] Decide D2 how Python writes (psycopg + plain SQL, upsert, one transaction per batch; DB user rights) -> ADR;
  dependency `psycopg` approved first
- [x] `quant/batch.py`: load prices from the DB (not the CSV) up to the last close, fit/predict with the S1 model,
  write forecasts + the run row; dry-run mode for local
- [x] `risk` context (exists as an empty facade): `RiskForecast` per DESIGN 6.3, port + JDBC adapter,
  `RiskFacade.getForecast(ticker)` / `getForecasts(asOf)`, `RiskFacadeIT` (Testcontainers) on rows written as the
  batch writes them
- [x] A contract test: the batch's insert matches the Flyway schema (pytest against a Testcontainers / CI Postgres, or
  a Java IT running the Python SQL)
- [x] `morning-pipeline.yml`: quant batch after the price refresh, before news (DESIGN 7.2)
- [x] CI `quant-eval.yml`: the walk-forward comparison on `quant/**` changes (free, no LLM); gate per DESIGN 10

No AI in this slice.

### Slice 6 — Portfolio VaR and risk alerts
- [x] Decide -> ADR:
  - P3 portfolio VaR: weighted sum (upper bound, no diversification) vs EWMA covariance (RiskMetrics) vs historical
    simulation of the portfolio; uses the W1 weights;
  - A1 alert rules: forecast vol > 1.5x its 60-day average (DESIGN 7.2), a VaR breach yesterday, portfolio VaR above
    a per-risk-profile limit; thresholds in YAML; one alert per rule / subject / day (idempotent);
  - E1 `RiskAlertRaised`: in-process event only, no Kafka topic until a consumer needs it (ADR 0011 rule)
- [x] `risk_alerts` table; `AlertRules` pure domain + unit tests; `RiskFacade.evaluateAlerts(asOf)` / `getAlerts`
- [x] Job `risk-alerts` (`JobName`, `JobService`, stale-batch check via `quant_runs`); `morning-pipeline.yml` step 3
- [x] Alerts are text for the RM: fixed templates with the numbers, no LLM, no advice wording; through
  `compliance.checkText` (CLAUDE.md rule 8)

No AI in this slice.

### Slice 7 — Risk API
- [x] Endpoints: forecast vs realised volatility history per instrument, VaR per portfolio, alerts (open / by date);
  OpenAPI + generated UI types; `docs/api.http` (happy path, 404, 400); controller ITs
- [x] Every number carries its model name / version and `data_through` (DESIGN principle: every number has a source)

No AI in this slice.

### Slice 8 — UI: Risk on Portfolio and Dashboard
- [x] Dependency `recharts` named and approved first
- [x] Portfolio: forecast vs realised volatility chart, VaR with model name / version and date, alerts list, position
  heatmap; Dashboard: alert count per portfolio; loading / empty / error states; mapper unit tests
- [x] `ui-verify` green
- [x] Skill for the quant model pattern (e.g. `quant-model`: walk-forward, leakage tests, gate, MLflow, batch contract),
  now implemented once
- [x] M3 wrap-up: README, DESIGN 6.3 / 7.2 / 8 rows as built
- [ ] Merge the stacked M3 PRs to `master` (yours: needs CI to run)

No new AI in this slice.

## AI experiments (2027-01-18 to 2027-01-31)

Between M3 and M4. Every variant is an AI decision and every Batch API run is paid: ask, with the cost in USD.

### Week 1 — Retrieval misses and a held-out set
- [ ] Report on the answerable questions that miss on retrieval: passage needed, what was found, the needed passage's
  rank. Today 10 of 38 answerable questions get no answer (9 of them without the anchor retrieved; 13 answerable lack
  the anchor in total, `evals/results/research-answer/latest.md`)
- [ ] Support for a held-out set of 15 questions that the maintainer writes (format, checks, run; Claude writes none)

### Week 2 — Variants and the classification matrix
- [ ] Two retrieval variants measured on the held-out set: reranker, contextual chunks
- [ ] Classification eval matrix (moved from the M6 backlog, ADR 0018): Sonnet 5.5 vs Haiku 5.5, with and without
  few-shot, through the Batch API

## Backlog (one line each)

Each milestone is split into numbered slices (like [M1](#m1-f2--news-pipeline)) before its first session; see the
Planning section in `CLAUDE.md`.

UI slices per milestone follow [ADR 0007](decisions/0007-ui-delivery-strategy.md). Every AI text carries the AI marker;
every screen has loading, empty and error states. Contingency cut order (nothing planned to be cut) is in the ADR.

- [x] **M1 (F2)** News pipeline: see the [M1 section](#m1-f2--news-pipeline) above
- [x] **M2 (F3)** Research (RAG over SEC filings and news): see the [M2 section](#m2-f3--research-cited-qa-over-sec-filings-and-news) above
  (D1 embedding revisit -> slice 3, prompt v2 + eval comparability -> slice 1, Research UI -> slice 10)
  - [ ] Classification prompt v3 (ADR 0024): `PRODUCT` still predicted 47x for 14 true, relevance `HIGH` 34x for 18;
    `OTHER` -> `MACRO` (10); item listed under a related ticker (`KO` vs `COKE`); definitions + synthetic examples only
  - [x] Finish the local embedding model comparison (slice 4 item, ADR 0028): qwen3-embedding:0.6b, then decide;
    drop `briefwise_cmp_gemma` / `briefwise_cmp_qwen` (2026-12-14: keep nomic, ADR 0041; databases dropped)
- [ ] **M3 (F4)** Volatility/VaR forecast, risk alerts, backtest, MLflow: see the [M3 section](#m3-f4--risk-volatility-and-var-forecasts-backtest-alerts) above
  (portfolio data rules -> slice 1, UI -> slice 8)
- [ ] **M4 (F5)** Morning brief, approval workflow, MCP server, trajectory eval (target 2027-03-14)
  - [ ] Tool calling in the "investigate large moves" step: the model picks which tools to call (tool access is an AI
    decision: ask)
  - [ ] Workflow vs agent comparison for that step, same cases: quality, cost, latency -> ADR
  - [ ] Trajectory eval: score which tools were called, with what arguments and in what order, not only the answer
  - [ ] Same-event grouping in the brief / summary (ADR 0032 option 3): embeddings where the summary is built,
    measured on the labelled duplicate pairs with `evals/labelling/d1_embedding_similarity.py`
  - [ ] Role `ADMIN` on `POST /api/admin/jobs/{job}/run` (open until login exists, ADR 0016)
  - [ ] UI: Login (httpOnly cookie + CSRF), route guard, role-based nav, 401/403 states; Brief screen (SSE progress, sections + citations, violations, edit, Approve disabled while violations open, Reject with reason, `isFallback` banner, change history); briefs awaiting approval on Dashboard; Playwright smoke (local); reassess server-state library
  - [ ] Summary ids (M1 follow-up 3): the upsert keeps the first row `id` while the domain makes a new UUID per
    save; decide when briefs start referencing summary ids
  - [ ] Jobs minor (found 2026-11-07): `JobsFacade` exposes the domain enums `JobTrigger` / `JobStatus` instead of view
    types (ADR 0006 1a); `briefwise.jobs.risk-alerts` / `brief` exist in config but not in `JobName` (until M3/M4)
- [ ] **M5 (F6)** Red-team, guardrails, MODEL_CARD / AI_RISK_ASSESSMENT / SECURITY (target 2027-04-11)
  - [ ] MODEL_CARD + README: eval labels drafted by Claude, maintainer as stand-in domain expert, label bias
    ([DESIGN 10](DESIGN.md#10-evaluation-strategy) "Domain expert in the loop")
  - [ ] UI: "suspected injection, content withheld" state + test; UI section in `SECURITY.md` (XSS rule, cookie auth).
    For research answers (moved from M2 slice 10): first record how many sources screening withheld and return it
- [ ] **M6 (F7)** Hardened pipeline, eval gating in CI, observability, demo video (target 2027-05-02; portfolio
  ready 2027-05-16)
  - [ ] LangGraph version of the "investigate large moves" step, with a comparison table (Python dependency). The first
    item to cut after the improvements weeks
  - [ ] Turn on the weekday `morning-pipeline` (repo variable `PIPELINE_ENABLED=true`; moved from M1): your decision,
    a few cents a day of Haiku classification against Neon, capped by the daily budgets
  - [ ] `research-answer` replay recordings for the demo (moved from M2 by ADR 0040): a fixed set of demo questions
    recorded against the demo data with a pinned clock -> `evals/replay/research-answer.jsonl`
  - [ ] `ai_generation_log` retention ([DESIGN 13.6](DESIGN.md#136-storage-retention)): full text 30 days, then hash + metrics only
  - [ ] Retention for the rest of the data (today nothing is ever deleted): decide what `news_items` (+ tickers,
    classifications), `news_outbox` (published rows), `news_portfolio_summaries`, `ai_daily_usage` and eval results
    keep and for how long (audit needs vs Neon free tier 0.5 GB); a scheduled cleanup job step; a storage-size check
    (warn before the Neon limit) -> ADR
  - [ ] Classification eval: Alpha Vantage baseline (ADR 0018 backlog)
  - [ ] UI: Admin (run now per job, token usage vs budget, cost summary + chart), last pipeline run on Dashboard, multi-stage Dockerfile serving the UI from Spring + `demo` Compose profile, Playwright in CI against `demo`, light mode, Evals screen
  - [ ] `docker-compose.yml` `demo` profile (M0 line ticked too early): app image + UI, with the UI item below
  - [ ] Optionally make `classification-eval` a required check (path-filtered: required checks stay pending on PRs
    that do not trigger it)
- [ ] **Production-readiness review (after M6, before calling the project done)** Briefwise is a one-person learning
  and portfolio project (GitHub Actions + Neon, <= 5 CHF/month, synthetic data). Write a full analysis (an ADR plus
  a doc, e.g. `docs/PRODUCTION_GAP.md`) of what would change for real use in a bank, comparing "today" vs
  "production" for each area:
  - Deployment and runtime: always-on services, containers/Kubernetes, environments (dev/test/prod), blue-green, IaC.
  - Scaling and availability: stateless app, DB replicas, Kafka cluster (multi-broker), SLOs, DR/backups.
  - Data: real market data licences (Yahoo is not allowed for commercial use), adjusted-close handling and
    corrections, lineage, retention, client data (real portfolios, PII), data residency (e.g. Swiss/EU).
  - Security and compliance: identity (SSO/OIDC, RBAC for RMs), secrets management, audit trail, encryption,
    pen-test, FINMA / GDPR / model-risk rules, vendor risk for LLM providers (data leaves the bank?).
  - AI specifics: private/self-hosted or enterprise LLM contract, eval gating, drift monitoring, human-approval audit.
  - Observability, performance and quality (gaps found 2026-11-01): metrics beyond `health` (Micrometer/Prometheus:
    classification latency, fallback rate, consumer lag, budget use), alerting and SLOs (today only GitHub's email on
    a failed run), measuring the DESIGN 12 latency targets (nothing measures them) and load tests, resilience beyond
    timeout + retry (circuit breaker, ADR 0005/0012), coverage (JaCoCo), static analysis (Checkstyle/Spotless,
    SpotBugs/Error Prone, Sonar), security scans in CI (CodeQL, dependency scan, secret scan, SBOM), DB backups and
    restore drills (Neon), migration rollback strategy, API rate limiting.
  - Tools and technologies: re-check each choice (Postgres+pgvector vs dedicated vector DB, Resilience4j, MLflow,
    observability stack, CI/CD, Spring Boot upgrade policy) and cost at real volume.
  - Output: a table of decisions to revisit, risks and an estimated effort; do not change DESIGN without asking.

## Domain Questions Log

Doubts about the domain model. Add new ones at session end; resolve them in an ADR or DESIGN update.

| Date | Question | Status |
|---|---|---|
| 2026-10-16 | Could `MorningBrief` (sections, citations, status history) become a God object? Candidate split: `BriefDraft` vs `ApprovedCommentary` ([6.3](DESIGN.md#63-domain-model-sketch)) | Open (decide at M4) |
| 2026-10-16 | `Position.weight` is stored. Should it be derived from quantity x latest price (stale-weight risk once prices move)? | Decided: derived ([ADR 0042](decisions/0042-portfolio-data-rules.md)) |
| 2026-10-16 | Risk profile lives on the client. What if one client has portfolios with different mandates? Ties to DESIGN 18 "brief per portfolio or per client" | Open (decide at start of M4) |
| 2026-10-16 | Facade view records duplicate domain records. Keep per-context views, or share read models via `shared`? | Open (revisit when `risk`/`brief` consume them) |
| 2026-10-18 | Snapshot `close` is the adjusted close, so a refresh rewrites history, but `importSnapshot` is `DO NOTHING`. Add an upsert mode, or always reset `daily_prices` before re-import? | Decided: full history upsert ([ADR 0043](decisions/0043-price-refresh.md)) |
| 2026-10-18 | The instrument universe lives in `quant/universe.py` and in Flyway V4/V6. Single source, or a test that compares them (today only the snapshot-to-DB direction is tested)? | Open |
| 2026-10-18 | Approve is blocked while compliance violations are open (ADR 0007). Should an RM be able to override with a written justification (common in banks; needs its own audit trail)? | Open (decide at M4) |
| 2026-10-19 | What is `Relevance` relative to: the ticker's materiality in general, or a specific portfolio (weight, mandate)? Decides whether classification is per item or per portfolio | Decided: per holder of the ticker, weighting in code ([ADR 0014](decisions/0014-classification-output-shape.md)) |
| 2026-10-19 | ETFs (6 of 36 instruments) likely have no company news on Finnhub. Do held ETFs get news (e.g. via top holdings or macro news), or none? | None for now ([ADR 0009](decisions/0009-news-dedup-and-etf-news.md)); strategy (general news as `MACRO` first) to decide at M4 |
| 2026-10-21 | Finnhub licence forbids redistributing data "or derived results". May the hand-labelled golden set (real headlines) be committed once the repo is public, or only IDs/hashes plus labels, or synthetic headlines? Exports are git-ignored until then | Decided: committed only gpg-encrypted, results hold metrics only ([ADR 0018](decisions/0018-classification-eval.md)) |
| 2026-10-21 | A near-duplicate is linked to one ticker's original. If its URL is later fetched for a second ticker it stays `SKIPPED` even though the original may not concern that ticker. Acceptable? | Open (check on the labelled sample) |
| 2026-10-23 | Same-event duplicates (e.g. "KFC switches from Pepsi to Coke" vs "KFC plans a massive soda change") score 0.09–0.49 on headline trigram similarity, far below 0.6. Trigram dedup only catches re-syndication. Do we need semantic (embedding) dedup, and where: ingest or classification? | Decided: trigram stays, grouping at the M4 brief ([ADR 0032](decisions/0032-news-dedup-stays-trigram.md)) |
| 2026-10-23 | `EventType` has no value for analyst rating / price-target changes (~20 labelled rows) or customer contracts (KFC/Coke). Add `ANALYST` and `CONTRACT`, or keep them in `OTHER`? | Decided: `ANALYST` added, contracts `PRODUCT`; 22 rows relabelled ([ADR 0014](decisions/0014-classification-output-shape.md)) |
| 2026-10-23 | Relevance is labelled per ticker ("would an RM whose client holds it want to see it?"), multi-ticker items once for the most affected ticker. Does the classifier output per ticker or per item? | Decided: per item + affected tickers ([ADR 0014](decisions/0014-classification-output-shape.md)) |
| 2026-10-24 | An item whose message ends in `news.raw.DLT` stays `RECEIVED` with its outbox row published, so nothing re-sends it. Who picks it up: a sweep of old `RECEIVED` items (e.g. in `classifyPending` or the job runner), a DLT replay tool, or both? | Decided: sweep in `classifyPending`, min-age 10m, cap 3 ([ADR 0016](decisions/0016-jobs-sweep-and-job-runner.md)) |
| 2026-10-24 | `NewsIngested` carries the first-fetched `ticker` (Kafka key, K2); DESIGN 6.4 sketches `NewsIngested(newsId, occurredAt)`. Update the DESIGN sketch? | Done: DESIGN 6.4 updated (2026-10-24) |
| 2026-10-21 | Should `ai_generation_log` reference the business object it was generated for (e.g. `newsId`, `briefId`)? Today only feature + correlation ID link a call to its input; an audit ("which call produced this classification?") may need a direct reference | Decided: nullable `subject_id` ([ADR 0014](decisions/0014-classification-output-shape.md)) |
| 2026-10-27 | The demo has no news (no Finnhub key). Seed it from `evals/replay/synthetic_news.sql` with matching replay fixtures, and where: a demo-only seed at startup or the M6 demo Compose profile? | Open (decide at M6, or earlier if the demo is shown) |
| 2026-10-28 | `sweep_attempts` counts every sweep pick, also a budget deferral (at most one per run). Over several budget-starved days a healthy item could reach `RETRIES_EXHAUSTED`. Count only failed attempts instead, or is the bound acceptable? | Open (watch the first weeks of pipeline runs) |
| 2026-10-28 | Should a stale `RECEIVED` item (e.g. several days old after a long outage) still be classified, or skipped as no longer relevant for the morning brief? | Summaries: excluded by the 24 h published window ([ADR 0017](decisions/0017-daily-portfolio-summary.md)); classification unchanged. Briefs: decide at M4 |
| 2026-10-28 | A summary point cites news ids, but the model can still state a fact (or number) that is not in the cited item. Do summaries need number grounding / a faithfulness check before M4, or is citation-by-id plus the RM's review enough for an internal text? | Open (decide with the M4 brief eval) |
| 2026-10-28 | The template fallback quotes third-party headlines verbatim, which can trip the recommendation rules ("Why you should buy Apple"). Violations are stored and shown. Should such points be dropped or reworded instead? | Open (watch real fallbacks) |
| 2026-10-28 | The summary is per portfolio; a client with several portfolios gets several summaries with overlapping news. Merge per client? Ties to DESIGN 18 "brief per portfolio or per client" | Open (decide at start of M4) |
| 2026-10-24 | A provider outage turns every item of that run into `UNCLASSIFIED` (`PROVIDER_ERROR`) for good. Should the sweep retry those too (with a cap), or is a visible but unlabelled item acceptable? | Decided: retried by the sweep within 48h, same cap ([ADR 0016](decisions/0016-jobs-sweep-and-job-runner.md)) |
| 2026-11-07 | `Portfolio` does not enforce "weights sum to 1"; only the V5 seed comment and `PortfolioFacadeIT` assume it, so a future write path could store 0.8 or 1.3. Enforce it in the domain (with a tolerance), in the DB, or not at all (e.g. allow cash as the remainder)? Ties to the stored-weight row (2026-10-16) | Open (decide at start of M3) |
| 2026-11-07 | `PortfolioDailyMove` rounds each contribution to 4 decimals before summing, so the total can differ from the exact weighted sum in the last digit. Keep per-position rounding (contributions add up to the shown total) or round only the total (more exact)? Matters once VaR / briefs quote portfolio numbers (number grounding) | Open (decide at start of M3) |
| 2026-11-07 | Unknown held instrument is handled two ways: `FacadeInstrumentMoves` treats it as "unpriced" (fail-soft, a data bug stays silent), `FacadeHeldInstruments` throws (fail-loud, ingest stops). One policy for both, e.g. fail-soft plus a warning / health check? | Open (decide at start of M3, before `risk` adds a third consumer) |
| 2026-11-07 | The classification `rationale` is AI text shown to the RM (feed, relevant news) but never goes through `compliance.checkText`; only the prompt asks for "no advice", and the 25-word limit is not enforced. Check it like the summary (rule 8 in CLAUDE.md), or accept it as RM-internal text that never reaches a client? | Open (decide before M4 brief reuses the labels) |
| 2026-11-07 | `NewsClassified` is published (`NewsProcessingService`) but nothing listens; the summary finds new HIGH items by DB query (`RegenerationGate`). Keep the event for a future consumer (M4 brief, M6 metrics), or drop it until one exists? | Open (decide at M4) |
| 2026-11-07 | Idempotency guarantees one stored result, not one LLM call: two concurrent deliveries (consumer + sweep, or a redelivery while the first call runs) can both pass `status = RECEIVED` and both pay. Accept (sweep min-age 10m), or claim the item first (e.g. a `CLASSIFYING` status or `SELECT … FOR UPDATE SKIP LOCKED`)? | Open (watch generation-log duplicates per `subject_id`) |
| 2026-11-07 | The budget gate runs before the replay advisor, so a replay hit (free) still needs a budget entry and is deferred when the budget is used up. Check the budget only for live calls? | Decided for `research-answer`: live calls only ([ADR 0038](decisions/0038-research-cited-answer.md)); news adapters follow when next changed |
| 2026-11-07 | The code gate calls `listPortfolios()` + `getInstrument()` per held ticker for every message, to compute COMPANY/FUND it does not need (N+1 per message). A held-tickers-only port, or a per-run cache? | Open (performance; revisit with M6 metrics or the production review) |
| 2026-11-07 | The only scheduled sweep is the weekday 04:30 UTC runner, but `provider-error-retry-window` is 48h: a Friday `PROVIDER_ERROR` is ~72h old on Monday and is never retried. Widen the window (e.g. 96h), count it in runs instead of hours, or accept? | Decided: window 96h ([ADR 0021](decisions/0021-job-run-limits-status-and-lock.md)) |
| 2026-11-07 | Items DLT'd or deferred in a run are younger than `min-age` when the sweep runs after the drain, so with one run a day they wait ~24h (72h over a weekend) and then fall outside the summary's 24h published window: they reach the feed but never a summary. Acceptable, a second sweep later in the run (after `min-age`), or a shorter `min-age` in the runner (lag is already 0 there)? | Open (watch the first pipeline runs) |
| 2026-11-07 | The `sweep` job step is `SUCCEEDED` even when every picked item `failed` (per-item exceptions are caught), so the runner exits 0 and GitHub sends no email (ADR 0016 promises failed runs are visible). A sweep stopped on deferral also stays `SUCCEEDED`, while `summarize` maps that to `SKIPPED`. Fail the step above a failure threshold, and map `stoppedOnDeferral` to `SKIPPED` like the summary? | Decided: `FAILED` when at least half the picked items failed, deferral `SKIPPED` ([ADR 0021](decisions/0021-job-run-limits-status-and-lock.md)) |
| 2026-11-07 | A failed regeneration overwrites a good summary: today's compliant summary is replaced by the template when a new HIGH item triggers a regeneration and the first call fails, or the re-ask still violates / defers (same UTC-date upsert). It heals on the next run, but the RM loses the compliant text in between. Keep today's compliant summary when the regeneration falls back, or accept (ADR 0017: a non-compliant draft must never be shown)? | Open (decide before M4 reuses summaries) |
| 2026-11-07 | "Run news now" (admin trigger) has no drain step, so `summarize` runs while the listener is still classifying the items just ingested. Today's summary is built without them, and the gate reopens it only for a HIGH item, so new MEDIUM news never reaches today's summary. Drain for the admin trigger too, skip `summarize` for admin runs, or accept? | Decided (2026-11-07): admin runs skip `summarize`; summaries come from the runner / scheduler |
| 2026-11-07 | `briefwise.job-runner.max-duration` (15m) bounds only publish and drain. A slow ingest, sweep (up to 200 sequential LLM calls) or summary can run until the workflow's 25-min timeout kills it, with no exit 1 from the app and no "leftovers for the next run" message. Give every step the deadline (stop between items), or treat max-duration as a wait limit only and document it? | Decided: deadline for sweep and summaries between items, ingest unbounded ([ADR 0021](decisions/0021-job-run-limits-status-and-lock.md)) |
| 2026-11-14 | A news item fetched for one ticker can be about a related company with another ticker (eval: an item under `KO` about Coca-Cola Consolidated, `COKE`). The model then names no ticker but rates it `MEDIUM`, which ADR 0023 rejects as invalid. Is "listed under a ticker" the same as "about the company"? Map related issuers (bottlers, subsidiaries, share classes) to the held instrument, let the model answer `LOW` for them, or accept as unclassified? | Open (prompt v3 / watch the live unusable rate) |
| 2026-11-15 | An unchanged filing keeps its stored screening, so a new injection pattern (ADR 0013 list) does not re-screen stored sections. Re-screen all sections when the pattern list changes (screening version per section)? | Open (decide with M2 slice 3 chunking, which skips suspected sections) |
| 2026-11-29 | Two fresh loads of the same snapshot can build slightly different HNSW graphs (random node levels): in slice 5 the index missed the exact rank-5 chunk of unanswerable case none-03 (0.6209 vs 0.6208), ANN recall@5 0.996 instead of 1.000, no gated number moved (contradicts the ADR 0035 "identical loads" finding). Gate on the exact scan, raise `ef_search` in the eval, or accept? | Open (revisit if a CI run flips on a boundary case; ADR 0036) |
| 2026-11-29 | Keyword and hybrid ties break by chunk id, and chunk ids are `UUID.randomUUID()` per load. So two fresh loads of the same snapshot give different keyword / hybrid numbers (hybrid filtered recall@5 0.303 vs 0.329, slice 6); vector (gated) is unaffected. Make chunk ids deterministic (name-based UUID from accession, item, ordinal, chunker version, model), or break ties by provenance instead of id? | Open (yours: log only; fix before keyword / hybrid is ever gated) |
| 2026-11-29 | Query rewriting reads fiscal phrases ("Q2", "last quarter") only with a stored 10-K; XOM has only 10-Qs and 8-Ks, so its quarters are not rewritten. Fall back to calendar quarters when no 10-K is stored (true for most December filers), or keep "unknown = no filter"? | Open (minor; ADR 0037) |
| 2026-12-01 | An answer refused by the compliance check is stored as `REFUSED` with no claims: the kept claims that broke the rule live only in the generation log (`generation_id`), and a replayed answer has no log row. Store them in the row (e.g. `rejected_claims`) for audit, or is the log enough? | Open (decide before the slice 10 UI shows refusals) |
| 2026-12-01 | A replayed answer only matches while its sources are byte-identical, and the daily move (`M1`) changes every trading day: research-answer recordings replay only against a pinned price snapshot (demo, eval), never against a live DB. Pin "as-of" for the move in the demo, or drop the move from the replay key? | Open (slice 9 recordings) |
| 2026-12-01 | News is screened twice: at classification and again before the answer prompt (ADR 0038). Store the screening result on the news item and reuse it, or keep screening at each use (cheap, regex)? | Open (minor) |
| 2026-12-30 | A stale instrument has `data_through` earlier than `as_of`. Should the RM see the forecast, not see it, or get an alert? | Open (slice 5 / 6) |
| 2026-12-30 | The production model was chosen on the same period that is reported. What out-of-sample check counts before an RM relies on it? | Open |
| 2026-12-30 | VaR is 1-day only; banks often require 10-day. Needed here? | Open |

## Open questions from DESIGN

See [DESIGN 18](DESIGN.md#18-open-questions). Not duplicated here.
