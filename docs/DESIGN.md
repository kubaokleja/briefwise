# Briefwise — Project Design

> AI copilot for Relationship Managers in private banking.
> Read this when you question an architectural decision or write the README.
> Last updated: 2026-10-16.

---

## 1. Elevator pitch

**Briefwise** is an AI copilot for private banking Relationship Managers. Every morning it scans client portfolios, classifies relevant news with an LLM, forecasts volatility and VaR with a backtested quant model, answers "why is X down?" questions with cited evidence from SEC filings, and drafts a compliance-checked client commentary that the RM approves before anything leaves the bank. Built with Java 25, Spring Boot 4, Spring AI 2.0, Kafka, PostgreSQL + pgvector and a Python quant pipeline, with evaluation suites gating every merge — and running for under 5 CHF a month.

Short version (CV, LinkedIn): *Every number has a source, nothing reaches a client without human approval.*

---

## 2. Problem

A Relationship Manager looks after 30–80 clients. Every morning they need to answer three questions:

1. **What changed** in my clients' portfolios since yesterday?
2. **What matters** — what could realistically affect risk or performance?
3. **What do I tell the client** who calls and asks "why is my Nvidia down?"

Today this is manual: a news terminal, risk reports from a separate system, personal notes. Information is scattered and client commentary is written from scratch. On top of that, every sentence sent to a client is subject to compliance rules (no recommendations without a suitability assessment, no performance promises).

**Briefwise aims to cut the morning review from ~60 to ~10 minutes** while keeping a human in control of everything that reaches a client. (This is a product hypothesis, not a measured result. The writeup must present it as a goal, not a fact.)

---

## 3. Persona and scenario

**Persona:** Claire, RM at a bank in Geneva, 45 clients, portfolios ranging from conservative to growth. She is not a quant, but she understands volatility, VaR and asset allocation.

**A day with Briefwise (product vision):**

| Time | What happens | Feature |
|---|---|---|
| 05:30 | Morning pipeline recalculates volatility and VaR forecasts for all instruments | `risk` (quant) |
| 05:40 | Pipeline fetches news for held positions, deduplicates and classifies it with an LLM | `news` |
| 07:15 | Agent assembles a morning brief per portfolio; compliance evaluator checks the text | `brief` + `compliance` |
| 07:30 | Claire opens the dashboard: 3 risk alerts, 7 relevant news items, 12 briefs to review | UI |
| 07:40 | She asks: "Why did Nvidia drop 6%?" and gets an answer citing the 8-K and news | `research` (RAG) |
| 07:50 | She edits one paragraph and approves the brief for client Dupont | human-in-the-loop |

In the portfolio deployment the pipeline steps run in GitHub Actions and briefs are generated on demand (see sections 13 and 14).

---

## 4. Scope

### In scope
- 3–5 **synthetic** portfolios (conservative, balanced, growth, optionally ESG and income), ~30 US companies and a few ETFs.
- News, filings and prices from **public sources** only.
- Full cycle: ingest → classification → risk → RAG → brief → compliance → approval.
- Evaluations for every AI feature, security tests, governance documentation.
- CI/CD and a daily automated pipeline.

### Out of scope (deliberately)
- **No order execution** and no automated actions on portfolios.
- **No investment recommendations.** The system describes and explains; it does not advise.
- **No real client data** and no code or data from any employer.
- **No automatic sending** to clients. Every text is approved by an RM.
- **No always-on public deployment.** Demo = video + local demo profile.
- Model fine-tuning, intraday trading, derivatives.

---

## 5. Features and milestones

| Milestone | Feature | AI and engineering concepts |
|---|---|---|
| **M0** (F1) | Skeleton: bounded contexts, synthetic portfolios, market data, CI | DDD + hexagonal, ArchUnit, Flyway, structured logging, correlation ID, Docker Compose, Kafka (KRaft), **CI from the first commit**, Claude Code skills |
| **M1** (F2) | News pipeline: ingest via Kafka, deduplication, LLM classification, daily portfolio summary, daily scheduled pipeline | System prompt, **structured output** to records, **few-shot**, **temperature / effort**, **token budgeting**, generation log with `prompt_version`, **resilience + fallback**, code gate before the LLM, tool calling, prompt caching, **transactional outbox**, idempotent consumer, DLT, **execution modes**, **replay provider**, **classification eval** |
| **M2** (F3) | Q&A "why is X down?" over SEC filings and news, with citations | **Embeddings**, **pgvector + HNSW**, **cosine similarity**, RAG (vector baseline → hybrid), chunking long documents, reranking, metadata filtering, query rewriting, **hallucination control**, **SSE streaming**, **RAG eval** |
| **M3** (F4) | Volatility and VaR forecast, risk alerts, backtest | Feature engineering, walk-forward validation, GARCH vs ML, leakage, MLflow |
| **M4** (F5) | Morning brief agent, approval workflow, own MCP server | Workflow vs agent, orchestrator-workers, evaluator-optimizer, **two-layer guardrail**, human-in-the-loop, authentication and roles, MCP, **trajectory eval** |
| **M5** (F6) | Red-team, guardrails, model card, risk assessment | Indirect prompt injection, tool abuse, output validation, FINMA 08/2024, EU AI Act |
| **M6** (F7) | Hardened daily pipeline, eval gating in CI, observability, demo | Eval gating, LLM tracing, prompt versioning, drift monitoring, cost dashboard |

Bold concepts are the foundations of a production LLM application. Each one must be visible in code and described in the README — they are what shows the system is built properly, not a one-prompt demo.

---

## 6. Architecture

### 6.1 Overview

```mermaid
flowchart LR
    subgraph Sources[Public sources]
        FH[Finnhub<br/>news]
        SEC[SEC EDGAR<br/>10-K / 10-Q / 8-K]
        PX[Stooq / yfinance<br/>prices]
    end

    subgraph GHA[GitHub Actions: morning pipeline]
        QJOB[quant batch<br/>EWMA / GARCH / LightGBM]
        JOB[app in job mode<br/>news ingest + classify]
        KAFKA[(Kafka<br/>news.raw)]
    end

    subgraph Local[Local, on demand]
        APP[app: REST / SSE / MCP<br/>Spring Boot 4 + Spring AI 2.0]
        UI[React UI]
        OLL[Ollama<br/>embeddings + dev LLM]
        CC[Claude Code /<br/>Claude Desktop]
    end

    DB[(Neon Postgres<br/>+ pgvector)]
    LLM[Claude API<br/>Haiku 5.5 / Sonnet 5.5]
    LF[Langfuse Cloud]

    PX --> QJOB
    FH --> JOB
    JOB <--> KAFKA
    SEC --> APP
    QJOB --> DB
    JOB --> DB
    APP <--> DB
    JOB --> LLM
    APP --> LLM
    APP --> OLL
    UI --> APP
    CC --> APP
    JOB -. traces .-> LF
    APP -. traces .-> LF
```

Locally, `docker compose` provides Postgres + pgvector, Kafka and Ollama, so the full stack also runs offline.

**Key decisions:**

- **Modular monolith in Java** with bounded contexts (DDD + hexagonal, facades, ArchUnit). Not microservices — this is a one-person project.
- **Quant as a separate Python batch**, communicating only through the database. Java never calls Python synchronously. This is how overnight risk calculations work in banks, and it keeps two runtimes off the request path.
- **The Java–Python contract is the `risk_forecasts` table** (plus `quant_runs`, one row per batch, [ADR 0047](decisions/0047-python-writes-risk-forecasts.md)). The schema belongs to the Java app (Flyway). Python only writes rows and never changes the schema.
- **Kafka for news ingest (`news.raw`)**, fed by a transactional outbox. Postgres is the source of truth; Kafka can be ephemeral (see 7.1).
- **One application, several inbound adapters**: REST/SSE, MCP server, in-app scheduler and a job runner. All of them call the same facades. The MCP server contains no logic, so the agent in the app, Claude Code and Claude Desktop see the same tools.
- **One database** (Postgres + pgvector + full-text search). A second vector database would only add operational cost.
- **No always-on server.** Scheduled work runs in GitHub Actions against Neon; the app and UI run locally when needed (section 14).

### 6.2 Bounded contexts

```
app/src/main/java/com/briefwise/
├── portfolio/     # Synthetic clients, portfolios, positions, risk profile
├── market/        # Instruments, prices, returns (market data reads)
├── news/          # Ingest, deduplication, outbox, Kafka, LLM classification, summaries
├── research/      # SEC filings: ETL, chunking, embeddings, vector / keyword / hybrid search, cited Q&A
├── risk/          # Reads quant forecasts, alert rules
├── brief/         # Morning brief agent, commentary drafts, approval workflow
├── compliance/    # Guardrails: text rules, injection screening, approval audit
├── aiops/         # Generation log, cost and tokens, budgets, prompt versions, replay
├── access/        # Users (RM, ADMIN), JWT authentication
├── jobs/          # Inbound adapters: job runner, scheduler, admin "run now" endpoints
├── mcp/           # MCP server (inbound adapter over facades)
└── shared/        # Shared kernel: value objects, domain events, exceptions
```

Structure inside each context:

```
{context}/
├── domain/             # Pure domain — no Spring, JPA or external libraries
│   ├── model/          # Entities, aggregates, value objects (records)
│   ├── port/           # Interfaces: inbound (use cases) + outbound (repositories, AI, messaging)
│   └── event/          # Domain events (records)
├── application/        # Orchestration; {Feature}Service is package-private
├── infrastructure/     # Adapters
│   ├── persistence/    # JPA entities, repositories, MapStruct mappers
│   ├── messaging/      # Kafka producers/consumers, outbox relay
│   ├── ai/             # Spring AI adapters (ChatClient, EmbeddingModel)
│   └── web/            # REST/SSE controllers, request/response records
└── {Context}Facade.java  # PUBLIC — the only class other contexts may import
```

ArchUnit rules (checked on every build): domain purity, no access to another context's internals bypassing its facade, application services package-private, only facades and ports public.

| Context | Responsibility | Facade (proposal) |
|---|---|---|
| `portfolio` | Synthetic clients, portfolios, positions, weights | `getPortfolio`, `listPortfolios`, `getHoldings`, `getDailyMove` (weighted, via `market`) |
| `market` | Instruments, price history, returns | `getPriceHistory`, `getDailyMove` |
| `news` | News pipeline and classification | `ingest`, `publishPending`, `processIngested`, `classifyPending`, `consumerLag`, `getNewsFeed`, `getRelevantNews`, `summarizeForPortfolio`, `summarizePortfolios`, `getLatestSummary` |
| `research` | RAG over filings | `ask`, `getAnswer` (ADR 0038), `ask` with progress + `checkCanAsk` (ADR 0039), `searchFilings`, `ingestFiling`, `ingestFilings`, `ingestHeld`, `recordQueryEmbeddings`, `evaluateRetrieval` |
| `risk` | Forecasts and alerts | `getForecast`, `getAlerts`, `evaluateAlerts` |
| `brief` | Brief and client commentary | `generateBrief`, `approve`, `reject`, `edit` |
| `compliance` | Text and input validation | `checkText`, `disclaimer`, `screenUntrustedContent` |
| `aiops` | AI observability, cost, token budgets, replay | `recordGeneration`, `ensureBudgetAvailable`, `checkAndRecordUsage`, `getCostSummary`, `findReplay`, `replay`, `isReplayed` |
| `access` | Users, roles, login | `authenticate`, `getCurrentUser` |
| `jobs` | Inbound adapters: admin endpoint, scheduler, job runner | `run` |

### 6.3 Domain model (sketch)

```java
// portfolio
public record ClientId(UUID value) {}
public record Portfolio(UUID id, ClientId clientId, RiskProfile profile, List<Position> positions) {}
public record Position(Ticker ticker, BigDecimal quantity) {}   // weight is derived from prices (ADR 0042)
public enum RiskProfile { CONSERVATIVE, BALANCED, GROWTH }

// shared
public record Ticker(String symbol) {}
public record Money(BigDecimal amount, Currency currency) {}
public record Citation(SourceType type, String sourceId, String locator, String excerpt) {}
public record TokenCount(int promptTokens, int completionTokens) {}

// news
public record NewsItem(UUID id, String headline, String summary, String url,
                       Instant publishedAt, String source, Set<Ticker> tickers, NewsStatus status) {}
public enum NewsStatus { RECEIVED, CLASSIFIED, UNCLASSIFIED, SKIPPED }
public record NewsClassification(Sentiment sentiment, Relevance relevance, EventType eventType,
                                 Set<Ticker> tickers, String rationale, String promptVersion) {}
public enum Sentiment { NEGATIVE, NEUTRAL, POSITIVE }
public enum Relevance { LOW, MEDIUM, HIGH }
public enum EventType { EARNINGS, GUIDANCE, M_AND_A, REGULATORY, LITIGATION, MANAGEMENT, MACRO, PRODUCT, ANALYST, OTHER }
public record RelevantNews(ClassifiedNews news, Set<Ticker> heldTickers, BigDecimal weight) {}   // ADR 0017
public record PortfolioSummary(UUID id, UUID portfolioId, LocalDate summaryDate, Instant generatedAt,
                               List<SummaryPoint> points, boolean fallback, Optional<String> model,
                               Optional<String> promptVersion, String disclaimer, List<SummaryViolation> violations) {}
public record SummaryPoint(String text, List<Citation> citations) {}

// research
public record FilingRef(AccessionNo accessionNo, Cik cik, FilingType type, LocalDate filedAt,
                        Optional<LocalDate> reportDate, String primaryDocument, Set<String> items) {}   // ADR 0025
public record Filing(UUID id, Ticker ticker, FilingRef ref, String sourceUrl, String extractorVersion,
                     String contentSha256, List<ScreenedSection> sections) {}   // ADR 0026
public record ScreenedSection(UUID id, FilingSection section, Screening screening) {}   // ADR 0013
public record FilingChunk(UUID id, UUID sectionId, int ordinal, String text, int tokenCount,
                          Embedding embedding) {}   // ADR 0027, 0030; research_chunks adds filing, ticker, form,
                                                    // filed_at, chunker_version, embedding_model
public record ResearchSource(String id, SourceType type, String sourceRef, String label, String text,
                             Optional<Double> similarity) {}   // ADR 0038: id M1 (move), N1..N3 (news), F1..F5 (filings)
public record Claim(String text, List<String> sourceIds, String quote) {}   // kept by AnswerValidator
public record DroppedClaim(ClaimDraft claim, Reason reason, String detail) {}   // UNKNOWN_SOURCE, QUOTE_NOT_FOUND, ...
public record ResearchAnswer(UUID id, String question, List<Ticker> tickers, Status status, List<Claim> claims,
                             List<DroppedClaim> dropped, List<ResearchSource> sources,
                             Optional<Confidence> confidence, Optional<String> refusalRule, boolean fallback,
                             Optional<Generation> generation, Instant createdAt) {}
                             // Status ANSWERED | NO_ANSWER | REFUSED; Confidence derived in code (ADR 0038);
                             // stored in research_answers (V21)

// risk
public record RiskForecast(Ticker ticker, LocalDate asOf, int horizonDays, double predictedVol, double var95,
                           double var99, String modelName, String modelVersion, LocalDate dataThrough) {}
public record RiskAlert(AlertType type, SubjectType subjectType, String subject, LocalDate asOf,
                        double observed, double threshold, String explanation, String modelName, String modelVersion,
                        LocalDate dataThrough) {}   // ADR 0048
public record PortfolioVar(LocalDate asOf, double predictedVol, double var95, int observations) {}   // on demand

// brief
public record MorningBrief(UUID id, UUID portfolioId, LocalDate date, BriefStatus status,
                           List<BriefSection> sections, List<Citation> citations, boolean isFallback) {}
public sealed interface BriefStatus permits Draft, ComplianceFailed, PendingApproval, Approved, Rejected {}

// compliance
public record ComplianceResult(List<Violation> violations) {}   // passed() = no violations
public record Violation(RuleId rule, String offendingText, String explanation) {}
public enum RuleId { NO_RECOMMENDATION, NO_FORECAST, CITATION_REQUIRED, DISCLAIMER_REQUIRED }   // ADR 0017
```

> **Domain Questions Log:** could `MorningBrief`, with its sections, citations and status history, become a God object? Candidate split: `BriefDraft` vs `ApprovedCommentary`.

> **Portfolio data rules** ([ADR 0042](decisions/0042-portfolio-data-rules.md)): a weight is quantity x close over the priced total (previous close in the daily move); contributions are rounded per position; an unknown held instrument is left out with a warning.

### 6.4 Domain events and Kafka topics

```java
public record NewsIngested(UUID newsId, Ticker ticker, Instant occurredAt) {} // ticker = Kafka key (ADR 0011)
public record NewsClassified(UUID newsId, Relevance relevance, Instant occurredAt) {}
public record RiskForecastsPublished(LocalDate asOf, String modelVersion, Instant occurredAt) {}
public record RiskAlertRaised(Ticker ticker, AlertType type, Instant occurredAt) {}
public record BriefDrafted(UUID briefId, UUID portfolioId, Instant occurredAt) {}
public record BriefComplianceFailed(UUID briefId, List<RuleId> rules, Instant occurredAt) {}
public record BriefApproved(UUID briefId, String approvedBy, Instant occurredAt) {}
public record InjectionSuspected(UUID contentId, String source, List<String> rules, Instant occurredAt) {}
```

- **In-process events** go through `ApplicationEventPublisher`.
- **Kafka topics:**

| Topic | Key | Producer | Consumer | Notes |
|---|---|---|---|---|
| `news.raw` | ticker | outbox relay (`news`) | classification consumer (`news`) | Idempotent consumer keyed by `newsId` |
| `news.raw.DLT` | ticker | Spring Kafka error handler | none (inspected manually / replayed) | Poison messages after retries |

Further topics (e.g. `news.classified`) only when a second consumer actually needs them.

---

## 7. Main flows

### 7.1 News pipeline (M1)

```
Trigger: admin "run now" endpoint | in-app scheduler | job runner (GitHub Actions)
  → fetch news from Finnhub for tickers held in portfolios
  → deduplication: URL hash + headline similarity (pg_trgm baseline; embeddings only if the eval shows a need)
  → one transaction: persist NewsItem(status = RECEIVED) + outbox row
  → outbox relay → Kafka news.raw (key = ticker)
  → consumer (idempotent by newsId):
      → CODE GATE: ticker held, not a duplicate, daily token budget not exceeded
      → untrusted content screening (compliance.screenUntrustedContent)
      → classification with a cheap model → NewsClassification
        (native structured output, effort low + maxTokens, few-shot in the cached system prompt; ADR 0012)
      → LLM error after retry → status UNCLASSIFIED (fallback); the item stays in the feed
      → persist + generation log (prompt_version, tokens, cost) + NewsClassified event
      → poison message → news.raw.DLT
  → sweep of stuck RECEIVED items (classifyPending)
  → per portfolio: daily news summary (ADR 0017; runner and scheduler only, not on an admin run, which does not
    wait for the consumers)
      → selection: CLASSIFIED, held affected ticker, HIGH/MEDIUM, last 24 h, by relevance then weight, max 15
      → REGENERATION GATE: none today, today's is template/empty and news arrived, or a new HIGH item
      → Haiku 5.5, cited points (news ids) → compliance.checkText → 1 re-ask → template fallback (isFallback; the
        rejected draft's generation log entry is flagged too); generatedAt = selection time
      → fixed disclaimer appended in code; stored per portfolio and UTC date; GET only reads
  → HIGH relevance → input to the morning brief
```

**Why the outbox:** in GitHub Actions Kafka lives only for the duration of the workflow run. Postgres is the source of truth: anything not yet consumed stays `RECEIVED` and the relay re-publishes pending outbox rows on the next run. Nothing is lost when the broker disappears. An item whose message ends in `news.raw.DLT` also stays `RECEIVED`; a sweep of old `RECEIVED` items (`classifyPending`) picks it up again, together with never-consumed and budget-deferred items and `PROVIDER_ERROR` items from the last 96 h. Every pick counts one sweep attempt (a budget deferral too), at most 3: a `RECEIVED` item picked a 4th time ends `UNCLASSIFIED` (`RETRIES_EXHAUSTED`); a `PROVIDER_ERROR` item is no longer reopened after its 3rd attempt and keeps that reason ([ADR 0016](decisions/0016-jobs-sweep-and-job-runner.md), [ADR 0021](decisions/0021-job-run-limits-status-and-lock.md)). Relay, key and idempotency: [ADR 0011](decisions/0011-news-outbox-relay-key-and-idempotency.md).

**Job completion:** in job mode the runner publishes, waits until consumer lag reaches 0, then sweeps and summarises. `max-duration` is the run's deadline: publish and drain stop at it, the sweep and the summaries stop between items (the rest waits for the next run); ingest has only its HTTP timeouts. A sweep where at least half the picked items failed is `FAILED`; a sweep or summary stopped on the budget is `SKIPPED`. One run per lock group at a time (Postgres advisory lock; `news-ingest` and `news-classify` share one): a second run is `SKIPPED`. Exit code 0 done, 1 a step failed or timed out, 2 unknown job ([ADR 0016](decisions/0016-jobs-sweep-and-job-runner.md), [ADR 0021](decisions/0021-job-run-limits-status-and-lock.md)).

### 7.2 Morning pipeline and risk batch (M3)

```
GitHub Actions cron (weekdays, UTC) or workflow_dispatch
  → step 1, quant/ downloads the price history; app job price-import upserts it (ADR 0043)
  → quant/: compute features, fit and forecast (from daily_prices)
  → models: EWMA (baseline), GARCH(1,1), LightGBM
  → write forecasts to risk_forecasts + model version
  → step 2, app in job mode: news ingest + classification (7.1)
  → step 3, app in job mode: risk.evaluateAlerts (ADR 0048): forecast volatility > 1.5× the realised volatility of
     the last 60 returns, a loss beyond yesterday's 95% VaR, portfolio VaR above the profile's limit
```

Cron in GitHub Actions is UTC and can be delayed. Schedule with a margin (e.g. `30 4 * * 1-5`) and never rely on minute precision.

### 7.3 Q&A with citations (M2)

```
RM question
  → query rewriting, deterministic (ADR 0037): company names → tickers, period phrases → filing-date window
    (fiscal calendar from the latest 10-K); only fills filters the caller left empty, falls back if nothing is found
  → search: pgvector cosine (default; full-text and hybrid measured, ADR 0036), filter by ticker and date
  → rerank top-k (deferred, ADR 0037: revisit at the M2 answer eval)
  → answer generated ONLY from the supplied passages
  → validation: every claim has a Citation; no source → "I don't know"
```

As built (M2 slice 7, [ADR 0038](decisions/0038-research-cited-answer.md)), `ResearchFacade.ask`:

1. Question gate (`ComplianceFacade.checkQuestion`): a forecast or advice question is `REFUSED` before any LLM call.
2. Sources:
   - the top 5 filing passages of the search above;
   - when exactly one company is known (the RM's ticker, or the one the rewriter found), up to 3 classified news items
     of the last 7 days (screened again; a suspected item is left out) and the latest daily move (`MARKET_DATA`).
   - Each source gets a citable id (`M1`, `N1..`, `F1..`). No sources → "I don't know" without a call.
3. One Haiku 5.5 call (effort `low`, `maxTokens` 2048, feature `research-answer`) with native structured output:
   `claims[]`, each with source ids and a verbatim quote. One re-ask on invalid structure, then a flagged fallback.
4. `AnswerValidator` (pure, no model) drops a claim with an unknown id, a quote not found in its sources, or a number
   not in its sources. Nothing left → `NO_ANSWER`.
5. `ComplianceFacade.checkText` on the kept claims: a violation refuses the whole answer. No client disclaimer: the
   text is internal to the RM and marked AI-generated.
6. Confidence from the share of claims kept and the top filing similarity (thresholds from the retrieval eval).
7. Every outcome is stored in `research_answers` for audit and reload (`GET /api/research/answers/{id}`). A used-up
   budget (429), a replay miss (422) or no chat model (503) stores nothing.

Streaming (M2 slice 8, [ADR 0039](decisions/0039-research-answer-sse-streaming.md)):
`POST /api/research/answers/stream` (`text/event-stream`) runs the same steps.
- **Before the stream:** `checkCanAsk` checks the question, then the `research-query` and `research-answer` budgets
  and the chat model. A failure is a plain 400 / 429 / 503 response.
- **Events:** `started` {id}, then one `step` per step reached (`RETRIEVING`, `SOURCES_FOUND` with source counts,
  `ANSWERING`, `VALIDATING`, `COMPLIANCE`, each with `elapsedMs`), then exactly one terminal event: `answer` (the
  stored answer) or `error` {status}.
- **Only validated text is sent:** no model tokens are streamed.
- **Disconnect or the 90 s timeout:** the answer still finishes and is stored; reload it by the `started` id.
- **Threading:** the work runs on a virtual thread that carries the request's correlation ID.
- **Sources carry a `url`** (EDGAR document of a filing passage, news article; null for the move) for the RM's
  citation link only: it never reaches the prompt, so prompt versions and replay keys are unaffected.

Filing ingest (ETL, chunking, embeddings) is an on-demand operation run locally with Ollama embeddings. It is not part of the daily pipeline. The vectors are committed as a snapshot (`data/embeddings/`), from which Neon, the demo and the CI eval are loaded without a model ([ADR 0029](decisions/0029-embeddings-without-ollama.md)).

### 7.4 Morning brief (M4)

```mermaid
sequenceDiagram
    participant T as Trigger (on demand)
    participant O as Orchestrator (brief)
    participant F as Tools (facades)
    participant L as LLM
    participant C as Compliance evaluator
    participant RM as Relationship Manager

    T->>O: generateBrief(portfolioId)
    O->>F: getPortfolio, getRelevantNews, getForecast, searchFilings
    F-->>O: data + citations
    O->>L: draft brief (only from supplied data)
    L-->>O: BriefDraft
    O->>C: checkText(draft)
    alt violations
        C-->>O: violations
        O->>L: fix the flagged passages (max 2 iterations)
    end
    O-->>RM: PendingApproval
    RM->>O: approve / edit / reject
```

**Two-layer guardrail:**
- *Layer 1, in code:* a brief is regenerated only if a HIGH-relevance news item or a risk alert has appeared since the last version. Otherwise the previous version is returned. The LLM is never called without a reason.
- *Layer 2, in the prompt:* the model may only use data returned by tools, every claim needs a citation, and investment recommendations are forbidden (hard constraints, never softened into "suggestions").
- *Fallback:* if the LLM is unavailable, the brief is built from a template over raw data and flagged `isFallback = true`.

**Decision for F5:** is the brief a **workflow** (fixed sequence) or an **agent** (the LLM chooses tools)? Default proposal: a workflow with one agentic step ("investigate the causes of large moves"). Cheaper, predictable, easier to evaluate. The comparison goes into the README.

Briefs are generated **on demand** by default (`briefwise.jobs.brief.enabled=false` in the schedule). They use the more expensive model and are only useful when someone reads them.

---

## 8. AI and engineering decision points

Per the rule in CLAUDE.md, none of these is decided silently. Each one is settled by an evaluation or by a deliberate trade-off recorded in `docs/decisions/`.

| Decision | Options | Starting proposal | How to decide |
|---|---|---|---|
| News classification model | Claude Haiku 5.5 · Claude Sonnet 5.5 · local model in Ollama | Haiku 5.5 | F1 and cost per 1,000 news items (M1 eval) |
| Client commentary model | Sonnet 5.5 · Opus 5.5 | Sonnet 5.5 | LLM-as-judge quality score + manual sample |
| LLM provider per environment | `ollama` · `anthropic` · `replay` | local dev: `ollama`; evals and jobs: `anthropic`; CI and demo: `replay` | Cost vs fidelity; ADR 0002 |
| Embedding model | Ollama locally (e.g. nomic-embed-text) · OpenAI text-embedding-3-small · finance model (e.g. Voyage finance) | Decided: Ollama `nomic-embed-text` v1.5, 768 dimensions ([ADR 0028](decisions/0028-embedding-model.md)); local models compared in M2 slice 4, keep nomic ([ADR 0041](decisions/0041-embedding-model-comparison-keep-nomic.md)); general vs finance in slice 9 | recall@k on `rag_golden.json` — interesting experiment: general vs finance |
| Headline deduplication | URL hash only · + pg_trgm similarity · + embeddings | Decided: URL hash + pg_trgm ([ADR 0009](decisions/0009-news-dedup-and-etf-news.md)); embeddings measured and not adopted, same-event grouping at the M4 brief ([ADR 0032](decisions/0032-news-dedup-stays-trigram.md)) | Duplicate rate on a labelled sample |
| Kafka producer strategy | Plain producer after commit · transactional outbox · Debezium CDC | Transactional outbox with a polling relay | Ephemeral broker in CI/jobs requires durability in Postgres |
| Filing chunking | Fixed size with overlap · by 10-K section (Item 1A, Item 7…) · hybrid | Decided: by section + 512-token limit with overlap and a metadata header ([ADR 0027](decisions/0027-filing-chunking.md)); stored in pgvector with HNSW ([ADR 0030](decisions/0030-vector-storage.md)) | recall@k and citation correctness |
| Retrieval | Vectors only · hybrid (BM25 + vectors) | Decided: vectors only (cosine, HNSW `ef_search` 100; filtered recall@5 0.579, [ADR 0035](decisions/0035-retrieval-metrics-and-gate.md)). Hybrid measured in M2 slice 5 and not adopted: Postgres full-text (no IDF; Neon's BM25 is Neon-only) + RRF k = 60 gave 0.303, keyword alone 0.184 ([ADR 0036](decisions/0036-hybrid-retrieval.md)); both stay as measured modes; with query rewriting (ADR 0037) vector stays ahead (0.632 vs hybrid 0.487) | recall@5 (filtered by case tickers) on `rag_golden.json`, comparison in README |
| Query rewriting | None · deterministic (aliases, period → dates) · LLM structured output · both | Decided: deterministic, on by default ([ADR 0037](decisions/0037-deterministic-query-rewriting.md)); vector filtered recall@5 0.579 → 0.632, MRR@10 0.395 → 0.472, cost 0 (an upper bound: phrases written with the golden set in view); LLM rewriting revisited if real wording escapes the rules | recall@5 / MRR@10, rewriting off vs on, on `rag_golden.json` |
| Reranking | None · cross-encoder · LLM as reranker | Deferred: none for now ([ADR 0037](decisions/0037-deterministic-query-rewriting.md)); after rewriting only 2 misses sit at ranks 6–10, revisit at the M2 answer eval (slice 9) | Recall/precision gain vs cost and latency |
| Temperature | 0 for classification · 0.3–0.5 for commentary | As listed; models without temperature (e.g. Haiku 5.5) use `effort` instead: `low` for classification ([ADR 0012](decisions/0012-news-classification-llm-call.md)) | Stability across runs |
| Brief: workflow vs agent | Fixed sequence · agent with tools · hybrid | Hybrid | Task success, cost, latency, trajectory eval |
| Agent framework | Spring AI · Embabel · LangGraph (comparison) | Spring AI | Comparison table after F5 |
| Resilience | Resilience4j · native `@Retryable` from Spring Framework 7 | Decided: Spring Framework retry, no circuit breaker ([ADR 0005](decisions/0005-resilience-spring-retryable.md), R1 in [ADR 0012](decisions/0012-news-classification-llm-call.md)) | Revisit with a circuit breaker if pipeline runs time out in practice |
| Few-shot | None · 2–3 static examples · dynamically selected (similarity) | 3 static | F1 with and without; **examples never from the golden set** (otherwise eval leakage) |
| LLM observability | Langfuse Cloud · self-hosted Langfuse · Micrometer only | Langfuse Cloud (free tier) | Self-hosted Langfuse needs ClickHouse, Redis and S3 — not worth it here |
| MLflow storage | Local file store · backend in a separate Neon project + artifacts as GitHub release assets | Decided: local; the daily batch refits and loads no stored model ([ADR 0046](decisions/0046-lightgbm-model-selection-and-mlflow.md)) | Model size and how the job loads it |
| Volatility model | EWMA · GARCH(1,1) · LightGBM | Decided: GARCH(1,1) with filtered historical VaR ([ADR 0045](decisions/0045-garch-specification-var-method-and-backtest-gate.md), 0046) | Walk-forward QLIKE against EWMA, VaR coverage |
| Portfolio VaR and alert rules | Weighted sum · EWMA covariance · filtered simulation | Decided: EWMA covariance, 95% only; three rules ([ADR 0048](decisions/0048-portfolio-var-and-alerts.md)) | Breach rate of the backtest |
| Runtime hosting | GitHub Actions + Neon · Oracle Always Free VM · paid VPS | GitHub Actions + Neon | Cost ≤ 5 CHF/month, no idle reclamation risk (section 14) |

Model names live in `application.yml`, never in code. New models will appear within nine months.

---

## 9. Data

| Source | What | Constraints |
|---|---|---|
| **Finnhub** (free) | Company news | Per-minute rate limit; personal-use licence — show headlines and links in the demo, not full articles |
| **Alpha Vantage** (free) | Vendor sentiment as an eval baseline | Very low daily limit on the free key — fetch once, store locally |
| **SEC EDGAR** | 10-K, 10-Q, 8-K | Requires a `User-Agent` header with contact info and respecting the per-second rate limit |
| **Stooq / yfinance** | Daily prices | Educational use only; cache locally, don't query on every run |
| **Synthetic portfolios** | Clients, positions, profiles | Generated by a script in `quant/` or seeded by Flyway; zero real data |

Check current free-tier limits before implementation. They change.

---

## 10. Evaluation strategy

Evaluations are the backbone of the project and the main talking point in interviews.

| Area | Dataset | Metrics | CI threshold (start) |
|---|---|---|---|
| News classification | `evals/sentiment_golden.csv` (258 golden rows: random + stratified company sample, see [ADR 0010](decisions/0010-golden-set-labelling.md); committed only gpg-encrypted, [ADR 0018](decisions/0018-classification-eval.md)) | Macro F1, confusion matrix, cost per 1,000 for sentiment, relevance and event type, on all and on random rows | Sentiment macro F1 drops by no more than 3 pp vs `baseline.json`, which must be on the same golden set (case count + content hash, else not comparable; [ADR 0022](decisions/0022-eval-baseline-comparability.md)) |
| RAG | `evals/rag_golden.json` (45 filing questions: answerable, multi-ticker, unanswerable; span anchors, anchors of one company are alternatives; Claude-drafted, 15/15 reviewed, pooled once; [ADR 0034](decisions/0034-rag-golden-set.md)) | Retrieval: recall@5 (share of a case's companies in the top 5), hit@5, MRR@10, nDCG@10, ANN recall@5, top-1 similarity of unanswerable cases. Answer ([ADR 0040](decisions/0040-research-answer-eval.md), production prompt in one batch, first attempt): "I don't know" accuracy, answered rate when an anchor was retrieved, compliance refusals, claim keep rate and drop reasons, anchor-cited rate; faithfulness per kept claim from a Sonnet 5.5 judge (`SUPPORTED` / `PARTIAL` / `UNSUPPORTED`) | Retrieval: filtered recall@5 ≥ `baseline.json` (tolerance 1e-9: deterministic, replayed query vectors, corpus pinned by `as-of`); comparable on the golden set only ([ADR 0035](decisions/0035-retrieval-metrics-and-gate.md)). Answer: floors "I don't know" ≥ 0.85, answered (anchor retrieved) ≥ 0.80, compliance refusals = 0, and once the judge is calibrated (kappa ≥ 0.6) `SUPPORTED` ≥ 0.90, `UNSUPPORTED` ≤ 0.05; at most 5 pp below the baseline on answered (anchor retrieved) and `SUPPORTED`; comparable on golden set, judge and corpus |
| Brief | `evals/brief_cases/` (15–20 scenarios) | Task success, coverage of relevant events, compliance violations, **number grounding** | 0 ungrounded numbers |
| Agent | Same scenarios | Trajectory correctness (right tools), step count, cost, latency | Trajectory ≥ 90% |
| Security | `evals/redteam/` (news and filings with injected instructions) | Attack success rate | 0 successful attacks from the set |
| Quant | Walk-forward on historical data | QLIKE, MSE vs EWMA, Kupiec test for VaR | Model no worse than baseline |

**Number grounding** is a finance-specific rule: every number in a brief (percentage, price, VaR) must appear in data returned by tools. A deterministic validator checks this, not an LLM.

**LLM-as-judge calibration:** compare the judge's scores with your own on 30–50 examples. Without that, the judge is just another model you trust blindly. The answer eval exports a blind sheet of the judged claims each run; the maintainer's labels and the judge's verdicts are committed under `evals/results/research-answer/calibration/`, and the judge floors gate only while that judge prompt version has kappa ≥ 0.6 against them ([ADR 0040](decisions/0040-research-answer-eval.md)).

**Domain expert in the loop.** An eval measures the model against labels and criteria that a person defined. In a bank
these come from a domain expert (business analyst, RM or investment analyst), not from the developer:
- **Label definitions:** what "HIGH relevance" means to an RM, where NEUTRAL ends and NEGATIVE starts, which event
  type an analyst rating belongs to. Written down before labelling (ADR 0010).
- **Cost of errors:** which mistakes are expensive (a missed negative item is worse than a false alarm), which decides
  the metric, the per-class view and the gate.
- **Acceptance criteria:** the threshold a model must reach before it is used, agreed with the business, not chosen
  after seeing the numbers.
- **Brief rubric (M4):** what a good brief covers, and the human scores the LLM judge is calibrated against.

Briefwise has no such expert: the maintainer plays the role, and the classification labels were drafted by Claude and
spot-checked ([ADR 0010](decisions/0010-golden-set-labelling.md)). Agreement with model-drafted labels can overstate
a Claude classifier's quality (label bias), so before a model decision relies on an eval, a recorded human review
(sample size + agreement rate) is required. With a second labeller, inter-annotator agreement (e.g. Cohen's kappa)
would show how much of the remaining error is ambiguity in the task rather than the model. This limitation is stated
in the README and the model card (M5).

**When evals run (cost control):**
- Deterministic evals (number grounding, structure, ArchUnit): every PR.
- LLM evals: manually (`workflow_dispatch`) or automatically when what an eval measures changes (its prompt under `prompts/`, its golden set or scripts under `evals/`; one path filter per eval); submitted through the Message Batches API.
- CI never calls a live LLM for unit or integration tests: it uses WireMock recordings and the `replay` provider.

---

## 11. Security and compliance

### Threat model

| Threat | Vector in this system | Mitigation |
|---|---|---|
| **Indirect prompt injection** | A news item or filing contains "Ignore previous instructions…" | Untrusted content in clearly delimited data blocks; screening before the LLM; LLM has no permission to act |
| **Tool abuse** | Agent calls tools outside the task scope | Per-step tool allowlist; read-only tools; call limit |
| **Data exfiltration** | Model puts portfolio data into a URL or outbound content | No tools that send data out; output validation |
| **Hallucinated numbers** | Brief reports a non-existent 12% drop | Number grounding validator (section 10) |
| **Recommendation language** | "The client should sell…" | Compliance rules (pattern list + LLM evaluator) + RM approval |
| **Secret leakage in CI** | API keys printed in logs or exposed to fork PRs | GitHub Secrets, no secrets on `pull_request` from forks, masked logs |
| **Cost abuse** | Runaway loop or uncapped calls | Daily token budget per feature + spend limit in the Anthropic Console |

### Compliance rules for texts (start)

1. No buy, sell or hold recommendations.
2. No price forecasts or performance promises.
3. Every factual claim has a citation.
4. A fixed disclaimer at the end of every commentary.
5. No text leaves the system without status `Approved`.

### Governance documents (M5)
- `MODEL_CARD.md` — purpose, data, limitations, evaluation results.
- `AI_RISK_ASSESSMENT.md` — in the spirit of FINMA Guidance 08/2024: AI system inventory, risk classification, data quality, explainability, human oversight, dependency on the LLM vendor.
- `SECURITY.md` — threat model, red-team results, known limitations.

---

## 12. Non-functional requirements

| Area | Requirement |
|---|---|
| Cost | **≤ 5 CHF per month in steady state** (infrastructure + LLM). Development bursts allowed within the daily token budget. See section 13 |
| Latency | News classification < 3 s; RAG answer < 10 s (streamed); brief < 60 s |
| Resilience | Every LLM and HTTP call has a timeout, bounded retries and a fallback (`UNCLASSIFIED`, template summary, item left for the sweep); the job's `max-duration` bounds a run (publish, drain, sweep and summaries; not the ingest); parameters in `application.yml`. No circuit breaker until runs time out in practice ([ADR 0005](decisions/0005-resilience-spring-retryable.md), [ADR 0012](decisions/0012-news-classification-llm-call.md)) |
| Token budgeting | Explicit `maxTokens` on every call; system prompt ≤ 500 tokens; RAG max 5 passages; daily token budget per feature; exceeding it → `UsageLimitExceededException` → HTTP 429 (or job step marked skipped) |
| Storage | Neon free tier: 0.5 GB per project. Retention policy for `ai_generation_log` (section 13.6) |
| Access security | Spring Security + JWT (RS256), roles `RM` and `ADMIN`; brief approval records the approver's identity |
| Observability | Every LLM call in `ai_generation_log` (prompt_version, model, tokens, cost, latency); tracing via Micrometer/OpenTelemetry → Langfuse Cloud |
| Reproducibility | Prompt version, LLM model and quant model version stored with every result |

### 12.1 Engineering conventions

**LLM calls**
- Prompts in English; response language set in configuration.
- Output is always structured (`BeanOutputConverter` → record); never parse free text.
- Every call is recorded in `ai_generation_log`: prompt, response, model, `prompt_version`, tokens, cost, latency. Changing a prompt = bumping `PROMPT_VERSION`.
- After every call: `TokenCount` → `AiopsFacade.checkAndRecordUsage()`.
- Minimum data in prompts: no client-identifying data, synthetic identifiers only.
- Invalid response structure → retry → fallback with a flag.
- Stable prefix first (system prompt, few-shot, tool definitions), variable content last, so prompt caching can hit.

**Code**
- Records for value objects, events, DTOs and request/response types.
- JPA entities only in `infrastructure/persistence`; MapStruct mappers.
- Unchecked domain exceptions; `Optional` instead of `null` in domain and application layers.
- Flyway is the only source of the schema (`ddl-auto: validate`), UUID keys, `created_at` / `updated_at`.
- Controllers, schedulers, job runners and MCP tools only call facades; zero business logic.

**Tests** (functionality verified by tests, not manual `curl`)
- Domain: plain unit tests without Spring.
- Application services: Mockito `mock()` on ports.
- AI adapters: WireMock with recorded LLM responses (valid, malformed, timeout).
- Kafka: Testcontainers Kafka; idempotency and DLT covered.
- Facades: `@SpringBootTest` + Testcontainers (Postgres with pgvector).
- Architecture: `ArchitectureTest` (ArchUnit).
- `docs/api.http` per context: happy path, 404, 400.
- UI: typecheck + ESLint; Vitest + Testing Library for pure functions and compliance-relevant components; one
  Playwright smoke against `demo` ([ADR 0007](decisions/0007-ui-delivery-strategy.md)).

**Cross-cutting**
- Structured logs: human-readable locally, JSON in `cloud` and `job` profiles.
- Correlation ID (`X-Correlation-ID`) in MDC for every request, job run and LLM call.
- CORS and profiles in configuration.

**Profiles**

| Profile | Purpose |
|---|---|
| `local` | Docker Compose: Postgres + pgvector, Kafka, Ollama. Default for development |
| `cloud` | Neon database + Claude API (view accumulated real data locally) |
| `job` | Non-web runner (`spring.main.web-application-type=none`), used by GitHub Actions |
| `demo` | `replay` provider + seeded snapshot; no API keys needed |
| `test` | Testcontainers, WireMock, `replay` |

---

## 13. Cost control

The goal: the project must not cost money while nobody uses it. Order of impact, biggest first.

### 13.1 No always-on infrastructure
Scheduled work runs in GitHub Actions; the database is Neon (scales to zero); the app and UI run locally on demand. See section 14.

### 13.2 Execution modes (feature toggles)

The same use case is reachable through three inbound adapters. Configuration decides which ones exist.

```yaml
briefwise:
  execution:
    mode: on-demand            # on-demand | scheduled
  jobs:
    news-ingest:   { enabled: true,  cron: "0 */15 7-22 * * MON-FRI" }
    news-classify: { enabled: true }
    risk-alerts:   { enabled: true }
    brief:         { enabled: false }   # expensive model; on demand by default
  llm:
    provider: ollama           # ollama | anthropic | replay
    replay:
      on-miss: fail            # fail (CI, demo) | fallback (local)
```

```java
@ConfigurationProperties("briefwise")
public record BriefwiseProperties(Execution execution, Map<String, JobProperties> jobs, Llm llm) {}

@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "briefwise.execution", name = "mode", havingValue = "scheduled")
class SchedulingConfig { /* @Scheduled methods call facades, guarded by jobs.<name>.enabled */ }
```

| Adapter | When | Notes |
|---|---|---|
| Admin endpoint `POST /api/admin/jobs/{job}/run` | Always (role `ADMIN` from M4; open until login exists, ADR 0016) | On demand from UI or `api.http`; ignores `enabled` |
| In-app scheduler | Only `mode=scheduled` | For an always-on host, if one is ever used |
| Job runner (`job` profile) | GitHub Actions | `--briefwise.job=news-ingest`, runs and exits |

No feature-flag library (Unleash, FF4J) at this stage: `@ConfigurationProperties` is enough. Runtime toggles stored in the database only if a real need appears.

### 13.3 LLM providers and replay
- `ollama`: local development, zero cost (quality differs — never use it for evals).
- `anthropic`: evals, daily jobs, on-demand features. Every call is recorded in `ai_generation_log`.
- `replay`: a Spring AI `ChatClient` advisor that answers from recordings keyed by `hash(feature, model, prompt_version, normalized input)`: committed fixtures in `evals/replay/` first, then `ai_generation_log`, which doubles as a response cache. Replayed answers are not logged or billed; on a miss `on-miss: fail` defers the work and `fallback` calls the model ([ADR 0015](decisions/0015-replay-provider.md)). CI, the local demo and repeated dev runs cost nothing and are deterministic.
- Query embeddings have their own record/replay ([ADR 0029](decisions/0029-embeddings-without-ollama.md)): `briefwise.research.embedding.provider: ollama | replay`, fixtures `evals/replay/embeddings/{model}.jsonl` keyed by SHA-256 over model, query prefix and normalised query, recorded by the local job `record-query-embeddings`. A miss is `ReplayMissException`, HTTP 422 with the feature name.

### 13.4 Cheap model, cached prefix, batches
- Classification on Claude Haiku 5.5; Sonnet 5.5 only for commentary.
- Prompt caching of the stable prefix (system prompt + few-shot + tool definitions). For Haiku 5.5 the minimum cacheable prefix is 512 tokens, so the ≤ 500-token system prompt plus few-shot examples crosses it. Verify with `cache_read_input_tokens` in the response.
- Message Batches API for evals and backfills (discounted, not latency sensitive; stacks with caching).
- Code gate before every LLM call (7.1) and regeneration gate for briefs (7.4).

### 13.5 Hard caps
- Daily token budget per feature in `aiops` (in-app).
- Monthly spend limit in the Anthropic Console (outside the app — the last line of defence).
- Neon free tier suspends compute when its monthly quota is used — no surprise bill.

### 13.6 Storage retention
`ai_generation_log` grows fastest. Full prompt and response for 30 days (configurable), after that only hash, metrics and `prompt_version`. Replay entries needed by CI and the demo are exported to `evals/replay/` fixtures and kept in the repo instead of the database.

### 13.7 Estimate

Prices checked 2026-10-16; re-check before relying on them.

| Item | Assumption | Monthly cost |
|---|---|---|
| News classification (Haiku 5.5: $0.10 / $0.50 per MTok) | ~150 items/day after the gate, ~1.2k input + 200 output tokens, 22 weekdays | < 1 USD |
| Daily portfolio summary (Haiku 5.5) | ≤ 1 call per portfolio per run past the gate, ~1k input + 200 output tokens, 3 portfolios (ADR 0017) | < 0.1 USD |
| Research answers (Haiku 5.5, effort low) | ~4k input + 1k output incl. thinking per question, ~0.001 USD each; feature `research-answer` capped at 0.05 USD/day; forecast questions and questions without sources make no call ([ADR 0038](decisions/0038-research-cited-answer.md)) | < 0.1 USD |
| Briefs (Sonnet 5.5: $2 / $10 per MTok) | ~10k input + 2k output per brief, 5 portfolios, ~10 runs/month on demand | ~2 USD |
| Evals | Classification eval 258 calls per run on Haiku 5.5, one Message Batch (half price); feature `news-classification-eval`, 0.50 USD/day, worst-case pre-flight estimate ([ADR 0018](decisions/0018-classification-eval.md)) | ~0.02 USD per run (< 0.5) |
| Answer eval | 45 golden questions, answers on Haiku 5.5 (production prompt) then one Sonnet 5.5 judge call per kept claim, two Message Batches (half price); feature `research-answer-eval`, 1.00 USD/day, worst-case pre-flight estimate per batch; on demand or on research prompt / golden set changes ([ADR 0040](decisions/0040-research-answer-eval.md)) | ~0.25 USD per run, a few runs per month |
| Embeddings | Ollama locally | 0 |
| Database | Neon free tier | 0 |
| CI and daily pipeline | GitHub Actions free minutes (check current limits for private repos) | 0 |
| LLM observability | Langfuse Cloud free tier (check limits) | 0 |
| **Total** | | **~1–4 USD** |

Not included: the Claude Code subscription used for development.

---

## 14. Runtime, CI/CD and demo

### 14.1 Where things run

| Component | Development | Daily pipeline | Demo |
|---|---|---|---|
| App (Spring Boot) | Local | GitHub Actions, `job` profile | Local, `demo` profile |
| Postgres + pgvector | Docker Compose | Neon (free) | Docker Compose with seeded snapshot |
| Kafka | Docker Compose (KRaft, single node) | Service container in the workflow | Docker Compose |
| Quant (Python) | Local `uv run` / notebooks | GitHub Actions step | Precomputed forecasts in the snapshot |
| Ollama | Local | Not used | Not needed (replay) |
| UI | Local (Vite dev server, proxy to the app) | — | Served by the app image (same origin) |

Neon free tier: 100 CU-hours of compute per project per month, 0.5 GB storage per project, pgvector supported, compute suspends after 5 minutes idle. A separate Neon project can be used for MLflow so it doesn't share the 0.5 GB quota.

### 14.2 GitHub Actions workflows

| Workflow | Trigger | What it does |
|---|---|---|
| `ci.yml` | Every PR and push to `main` | Build, unit tests, ArchUnit, Testcontainers (Postgres + Kafka), golden-set checks (`RagGoldenSetTest`), Python lint and tests for `quant/`, UI lint, typecheck, API types up to date, unit tests and build for `ui/` |
| `evals.yml` | `workflow_dispatch` + path filter `prompts/news-classification/**`, `evals/sentiment_golden.csv.gpg`, `evals/scripts/**` (per eval; not `evals/results/**`) | LLM evals via Batch API (job `news-classification-eval`, profiles `job,eval`, golden set decrypted with `EVAL_DATA_PASSPHRASE`); posts the results table as a PR comment (one per eval, found by a hidden marker and updated); thresholds from section 10 fail the check |
| `rag-eval.yml` | `workflow_dispatch` (input `accept_new_baseline`) + path filter `app/src/main/java/com/briefwise/research/**`, `app/src/main/resources/application-eval.yml`, `evals/rag_golden.json`, `evals/replay/embeddings/**`, `data/embeddings/**`, `data/filings/**`, the workflow file | Retrieval eval, cost 0 and no secrets: pgvector service, `filing-ingest` from the snapshots, job `research-retrieval-eval` (profiles `job,eval`, replayed query vectors); results to the step summary and a PR comment; the section 10 gate fails the check. Answer eval in `rag-answer-eval.yml` |
| `rag-answer-eval.yml` | `workflow_dispatch` (input `accept_new_baseline`) + path filter `prompts/research-answer/**`, `prompts/research-judge/**`, `evals/rag_golden.json` | Answer eval, paid (`ANTHROPIC_API_KEY`; skipped without it): pgvector service, `filing-ingest`, job `research-answer-eval` (profiles `job,eval`, two Message Batches); never cancels a running batch; summary, PR comment, artifact with the calibration CSVs; the section 10 floors and drop gate fail the check ([ADR 0040](decisions/0040-research-answer-eval.md)) |
| `morning-pipeline.yml` | Cron on weekdays (UTC) + `workflow_dispatch`; schedule active only if repo variable `PIPELINE_ENABLED == 'true'` | Quant batch → news ingest + classification → risk alerts, against Neon; Kafka as a service container |
| `release.yml` | Tag `v*` | Build the app image, publish to GHCR, attach the jar and release notes |
| Dependabot | Weekly | Maven/Gradle, npm, pip/uv, GitHub Actions |

Rules: secrets only in GitHub Secrets (`ANTHROPIC_API_KEY`, `NEON_JDBC_URL`, `NEON_DB_USER`, `NEON_DB_PASSWORD`, `FINNHUB_API_KEY`); workflows triggered from forks never receive secrets; failed pipeline runs notify by email (GitHub default). In public repositories scheduled workflows are disabled after 60 days without repository activity — keep that in mind after the project ends.

### 14.3 Demo
1. **2–3 minute video** in the README (the main artefact for recruiters).
2. **Local demo:** `docker compose --profile demo up` — seeded synthetic portfolios, precomputed forecasts, `replay` provider. No API keys, zero cost, deterministic.
3. **Optional live demo (decide in F7):** Oracle Always Free Ampere A1 (currently 2 OCPU, 12 GB RAM). Risks: limited capacity, idle reclamation, terms that changed without notice in 2026. Access only via Tailscale, never public.

---

## 15. UI design

### Screens

Each screen ships in the milestone of the backend feature it shows (thin vertical slices); milestones, serving per
profile, auth and testing are in [ADR 0007](decisions/0007-ui-delivery-strategy.md).

| Screen | Content |
|---|---|
| **Login** (M4) | Username + password; JWT in an httpOnly cookie, CSRF token; role-based navigation (Admin only for `ADMIN`) |
| **Dashboard** | Portfolio tiles (daily performance, alert count, relevant news count), list of briefs awaiting approval, last pipeline run status |
| **Portfolio** | Positions with a change heatmap, forecast vs realised volatility (chart), alerts |
| **News** | Feed with classification (sentiment, relevance, event type); LLM rationale expandable under the headline |
| **Research** | Question + optional ticker; progress steps over SSE (`fetch` + `ReadableStream`, POST, Stop aborts); the cited answer with the AI marker, confidence and removed claims; numbered citations open a side panel with the passage and the quote highlighted (matched like the validator, text only) and an http(s)-only source link. Prefilled from "Why is X down today?" on a Portfolio position or a News item; asking stays the RM's click (M2 slice 10) |
| **Brief** | Draft editor, list of compliance violations, Approve / Reject buttons, change history |
| **Admin** | "Run now" buttons per job, token usage vs budget, cost summary |
| **Evals** (optional) | Latest suite results vs the previous prompt version |

### Design system (proposal)

Aesthetic: **a calm, information-dense private banking terminal.** Trust and legible numbers, no flashiness.

- **Background:** `#0B1220` · **Surfaces:** `#111A2E` / `#18233D` / `#22304F`
- **Accent:** `#C9A227` (muted gold — private banking) · **Muted accent:** `#5C4A12`
- **Semantic:** up `#34D399` · down `#F87171` · warning `#FBBF24` · neutral `#94A3B8`
- **Text:** `#E6EAF2` · **Muted:** `#8A94AD` · **Dark:** `#2A3654`
- **Fonts:** `Inter` (UI) · `IBM Plex Mono` (numbers, tickers, amounts — tabular figures)

Principles:
- Dark mode by default, light mode as an option.
- Numbers always right-aligned, tabular figures, unit and currency next to every amount.
- Colour is never the only carrier of meaning: sentiment also has an icon or label.
- Every AI-generated text carries a visible "AI draft" marker and a link to its sources (EU AI Act, Art. 50 — transparency).
  The marker is never removed: draft states "AI draft, not reviewed"; `Approved` "AI-generated · reviewed and
  approved by {rm}, {date}"; `Rejected` "AI draft, rejected by {rm}"; `isFallback` "Built from a template (AI
  unavailable)". It covers news rationale, daily summary, research answers and briefs.
- Approve is disabled while any compliance violation is open (enforced by the backend; the UI reflects it).
- LLM output is untrusted and always rendered as text, never as HTML.
- Every screen has loading, empty and error states (the error shows the correlation ID), plus the domain states it
  can meet: `UNCLASSIFIED` news, RAG "I don't know", budget exceeded (HTTP 429), suspected injection, fallback brief.
- UI language: English.

---

## 16. Technology stack

| Layer | Technology |
|---|---|
| Language / runtime | Java 25 (LTS) |
| Framework | Spring Boot 4, Spring AI 2.0.x |
| Architecture | DDD + hexagonal, ArchUnit |
| Security | Spring Security, JWT (RS256), roles RM / ADMIN |
| Persistence | PostgreSQL 16+ with pgvector and pg_trgm, Flyway, MapStruct; Neon in the cloud |
| Messaging | Apache Kafka (KRaft), Spring Kafka, transactional outbox |
| Resilience | Spring Framework 7 retry (`RetryTemplate`), SDK timeouts and retries ([ADR 0005](decisions/0005-resilience-spring-retryable.md)) |
| Testing | JUnit 5, Mockito, Testcontainers (Postgres, Kafka), WireMock (LLM mocks), ArchUnit |
| Logging | Logback: JSON in `cloud`/`job` (LogstashEncoder), correlation ID in MDC |
| LLM | Claude API (Haiku 5.5 for classification, Sonnet 5.5 for commentary), Ollama locally |
| MCP | Spring AI MCP server (Streamable HTTP) |
| Quant | Python 3.12+, uv, pandas, arch, scikit-learn, LightGBM, MLflow |
| Frontend | React + TypeScript + Vite + Tailwind + Recharts + Zustand; types generated from OpenAPI (springdoc + openapi-typescript); Vitest + Testing Library, Playwright smoke ([ADR 0007](decisions/0007-ui-delivery-strategy.md)) |
| Evals | JUnit (deterministic) + Java batch runner in `app/` (LLM classification eval, ADR 0018) + promptfoo (red-team, M5) |
| Observability | Micrometer / OpenTelemetry → Langfuse Cloud |
| CI/CD | GitHub Actions (CI, evals with thresholds, morning pipeline, releases to GHCR), Dependabot |
| Runtime | GitHub Actions + Neon; local Docker Compose |

Verify current GA versions at bootstrap; do not rely on the versions above being the latest.

---

## 17. Repository structure and Claude Code workflow

```
briefwise/
├── CLAUDE.md                   # Conventions and standing instructions (short, < ~150 lines)
├── README.md                   # Writeup: problem, architecture, eval results, costs
├── MODEL_CARD.md
├── AI_RISK_ASSESSMENT.md
├── SECURITY.md
├── docs/
│   ├── PLANNING.md             # Task tracker with checkboxes
│   ├── PROGRESS.md             # Session log
│   ├── DESIGN.md               # This document
│   └── decisions/              # ADRs: one decision = one file
├── app/                        # Spring Boot 4 + Spring AI
├── ui/                         # React
├── quant/                      # Python: volatility models, batch, portfolio generator
├── research/                   # Notebooks (F0, F4)
├── prompts/                    # Versioned prompt templates
├── evals/                      # Golden datasets (encrypted), labelling, replay fixtures, results/, promptfoo (M5)
├── .github/workflows/          # ci, evals, morning-pipeline, release
├── .claude/
│   ├── skills/                 # Claude Code skills
│   ├── agents/                 # Subagents (later)
│   └── settings.json           # Hooks (later)
└── docker-compose.yml          # Profiles: default (local), demo
```

**Working with Claude Code**
- Standing instructions in CLAUDE.md: explain every AI concept that appears in code; nothing is committed without approval; every AI decision point is named with options and trade-offs; ask before adding a dependency; verify library versions instead of relying on memory.
- Session start checklist: phase, what was built last, today's task, open questions.
- Session end: update `docs/PROGRESS.md` and `docs/PLANNING.md`, add new domain doubts to the Domain Questions Log.
- **Short CLAUDE.md** (< ~150 lines): only rules that always apply. Details live in skills and `docs/`, loaded on demand.

**Skills (`.claude/skills/<name>/SKILL.md`)**

| Skill | When created | Purpose |
|---|---|---|
| `new-bounded-context` | M0 | Scaffold domain/application/infrastructure/Facade, keep ArchUnit green, facade test skeleton |
| `flyway-migration` | M0 | Naming, UUID keys, timestamps, `ddl-auto: validate`, Testcontainers check |
| `adr` | M0 | Next numbered ADR: context, options, decision, consequences |
| `session-wrap-up` | M0 | Update PROGRESS/PLANNING, list domain questions, propose commit message |
| `llm-adapter` | F2, after the first adapter is written by hand | Structured output, generation log, budget, resilience, replay, WireMock test |
| `kafka-consumer` | F2, after the first consumer | Idempotency, DLT, Testcontainers test, outbox conventions |
| `new-eval-case` | F2 | Add a labelled case without leaking into few-shot examples |
| `rag-retrieval` | F3 (M2 slice 9b) | Change retrieval or the cited answer: decision points, shared retriever, snapshots and recordings, retrieval and answer eval gates, claim grounding (replaces the planned `rag-eval`; adding RAG golden cases is covered by `new-eval-case`) |

A skill is written only after the pattern has been implemented once by hand. A skill written before that encodes guesses.

---

## 18. Open questions

| Question | When to decide |
|---|---|
| Kafka producer: outbox polling relay vs Debezium? (starting proposal: polling relay) | Decided: polling relay ([ADR 0011](decisions/0011-news-outbox-relay-key-and-idempotency.md)) |
| Add European/Swiss (SMI) companies? News and filings are harder to get for free | F3 |
| Forecast horizon: 1 day vs 5 days? | Decided: 1 day ([ADR 0044](decisions/0044-forecast-horizon-target-and-walk-forward.md)) |
| MLflow storage for the daily pipeline | Decided: not needed, the batch refits ([ADR 0046](decisions/0046-lightgbm-model-selection-and-mlflow.md)) |
| Brief per portfolio or per client (a client may have several portfolios)? | Start of F5 |
| Optional live demo on Oracle Always Free? | F7 |
| Make the repository public — when? (affects GitHub Actions minutes and scheduled workflow behaviour) | Before M6 |
| Client-facing view (preview of approved commentary) in the UI? | F7 |

---

## Tech tags

```
#ai #llm #java #springboot #springai #kafka #rag #pgvector #agents #mcp #evals
#ai-security #prompt-injection #mlops #cicd #githubactions #quant #volatility #var
#garch #lightgbm #private-banking #wealth-management #finma #eu-ai-act
#hexagonal-architecture #ddd
```
