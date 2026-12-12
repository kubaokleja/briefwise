# 0039. Research answer over SSE: progress steps and one validated answer, pre-checks before the stream

- Status: Accepted
- Date: 2026-12-12

## Context

M2 slice 8 adds a streaming variant of the cited research answer ([ADR 0038](0038-research-cited-answer.md),
[DESIGN 7.3](../DESIGN.md#73-qa-with-citations-m2)). The latency target is "RAG answer < 10 s (streamed)"
([DESIGN 12](../DESIGN.md#12-non-functional-requirements)). The Research UI (slice 10) reads the stream with
`fetch` + `ReadableStream`, because the request is a POST with `X-Correlation-ID` ([ADR 0007](0007-ui-delivery-strategy.md)).

**SSE (Server-Sent Events)** is a one-way HTTP response with content type `text/event-stream`. The server writes
named events (`event: step`, `data: {...}`) while it works, and the client reads them as they arrive. It is plain
HTTP, so it is simpler than WebSockets when only the server talks.

Decision point ST1 (PLANNING M2 slice 8) covers:
- what streams;
- event names and payloads;
- the server technology;
- the timeout;
- client disconnect;
- errors.

Constraints:
- Compliance ([DESIGN 11](../DESIGN.md#11-security-and-compliance)): text the RM sees must be cited and checked.
  The answer is validated claim by claim in code, then checked by compliance, only after the model finishes
  (ADR 0038).
- The budget gates run deep inside `ask()`: `research-query` before the query embedding, `research-answer`
  before the LLM call. Once an SSE response has started, its status code is already sent (200).
- The app is Spring MVC (`spring-boot-starter-webmvc`). WebFlux is not on the classpath.

## Options

**What streams**
1. **Progress steps, then one validated `answer` event.** The RM sees what is happening (retrieving, n sources,
   answering, validating) and then the final answer, which is the same as the stored one. Nothing unvalidated is
   shown. The first answer text arrives only at the end, after about one LLM call (a few seconds on Haiku 5.5).
2. **Stream answer tokens as the model writes them.** The first words arrive fast. But a claim that the validator
   later drops, or that compliance refuses, has already been on the RM's screen. Structured output (JSON claims)
   also streams badly: partial JSON has to be parsed for display. And the retry / re-ask would have to "take back"
   text.

**Errors that are known before any work (400, 429, 503)**
1. **Pre-check, then stream.** Before the stream opens:
   - validate the question;
   - check the budgets of `research-query` and `research-answer`;
   - check that a chat model is configured.

   These return plain ProblemDetail responses, the same as the POST endpoint. A rare race (the budget runs out
   between check and call) or a replay miss becomes an `error` event with the same status number. Cost: one extra
   budget read per request.
2. **Everything is an error event.** Simpler server. But the UI handles two error shapes for the same cause, and
   a 429 hidden inside a 200 response is invisible to HTTP-level monitoring.

**Client disconnect**
1. **Finish and store.** The work keeps running and the answer is stored as usual, so the audit trail is complete
   and paid tokens are not wasted. The first event carries the answer id, so the UI can reload it with
   `GET /api/research/answers/{id}`.
2. **Cancel.** Interrupt the worker; an LLM call in flight is abandoned and nothing is stored. It saves at most
   about 0.001 USD (ADR 0038). It leaves a gap in the audit log and needs interrupt handling in the adapter.

**Server technology**
1. **`SseEmitter` (Spring MVC)**: fits the existing stack, no new dependency. The work runs on a separate thread
   while the request thread is released.
2. **`Flux<ServerSentEvent>` (WebFlux / Reactor)**: the reactive way, natural for token streaming. It adds a second
   web stack, and the rest of the pipeline (JDBC, blocking HTTP clients) is blocking anyway.

**Worker thread and timeout**
1. **A Java 25 virtual thread per stream, 90 s timeout.** Virtual threads are cheap and made for blocking I/O. The
   LLM call allows 20 s per attempt, plus a re-ask and retries, so 90 s covers the worst case.
2. **Spring's `applicationTaskExecutor` (bounded platform-thread pool), 60 s.** The pool caps concurrency, which
   the budget already does. 60 s can cut off a retried call.

## Decision

- **What streams: option 1.** Progress steps, then exactly one validated terminal event. No unvalidated model text
  is ever sent.
- **Events** (all JSON data; every payload except `answer` has `correlationId`, which is also in the
  `X-Correlation-ID` response header):
  - `started` `{id, correlationId}`: the answer id, for a later `GET` if the client goes away;
  - `step` `{step, elapsedMs, filings?, news?, move?, correlationId}`. `step` is one of `RETRIEVING`,
    `SOURCES_FOUND` (with the source counts), `ANSWERING`, `VALIDATING`, `COMPLIANCE`. A step that does not
    happen is not sent: no sources means no `ANSWERING`, and a refused question has no steps at all;
  - terminal, exactly one: `answer` (the same JSON as the `POST /api/research/answers` response, unchanged, so it
    equals `GET /api/research/answers/{id}`) or `error` `{status, title, detail, feature?, correlationId}`;
  - the stream closes after the terminal event. There is no separate `done` event.
- **Pre-checks: option 1.** Before the stream starts, the facade checks the question and both budgets (and the
  configured chat model). A failure there returns a plain 400 / 429 / 503. Failures after the start are `error`
  events: 429 (budget race), 422 (replay miss), 503, or 500 for an unexpected error, which has a generic detail
  and is logged with the correlation ID.
- **Disconnect: option 1.** Finish and store. A failed send is ignored, and the work goes on.
- **Technology: `SseEmitter`** on a virtual thread. The MDC correlation ID is copied to the worker thread and
  echoed in the `X-Correlation-ID` header. Emitter timeout is 90 s; on timeout the client gets `error` 504 if
  it is still connected, and the answer is still stored when the work finishes.
- The application layer gets a progress **listener port** (no web types in `application/`). The non-streaming
  `ask` uses a no-op listener.

## Consequences

- The RM never sees text that the validator or compliance later rejects. The answer event is the stored answer,
  so a reload shows the same thing.
- Time to the first answer text stays one full LLM call. The step events show progress. The latency per step is
  logged and checked against the < 10 s target. If it is missed, token streaming would need a new ADR that solves
  showing text before it is validated.
- One extra budget read per streamed request. The race between pre-check and call is handled as an in-stream 429.
- An abandoned stream still costs tokens. Acceptable at about 0.001 USD per answer.
- Virtual threads have no concurrency cap. Rate limiting per user comes with login (M4); until then the daily budget
  is the cap.
- Revisit when the brief (M4) streams a longer text: Sonnet sections may need token streaming with a different
  validation model.
