# Prompt caching, daily budgets and the Batch API: all LLM calls

**Problem:** the project has 5 CHF per month. A loop, a retry storm or a large eval could spend it in one night.

**What we use:**
- *Code gate* first: no call if the item is already classified, no held ticker, and so on.
- *Daily budget* per feature (USD per UTC day), checked before the call and recorded after it. A feature without a
  budget or a model without a price stops the app at startup.
- *Prompt caching* of the stable prefix (system prompt and examples), strategy `SYSTEM_ONLY`, 5 minute TTL.
- *Batch API* for evals: half price, asynchronous. A worst-case cost estimate must fit the budget before submitting.

Classes: [UsageBudgetService](../../app/src/main/java/com/briefwise/aiops/application/UsageBudgetService.java),
[AnthropicBatchRunner](../../app/src/main/java/com/briefwise/shared/infrastructure/ai/AnthropicBatchRunner.java). Settings:
[application.yml](../../app/src/main/resources/application.yml). ADRs:
[0008](../decisions/0008-llm-daily-budget-gate.md), [0012](../decisions/0012-news-classification-llm-call.md),
[0019](../decisions/0019-price-by-configured-model-and-startup-check.md).

**Token counts:** we price four kinds apart: uncached input, cache write, cache read and output. Since Spring AI 2.1
the library's prompt token count includes the cached ones, so
[ChatTokenCounts](../../app/src/main/java/com/briefwise/shared/infrastructure/ai/ChatTokenCounts.java) takes them out;
otherwise they would be billed twice. A library upgrade can change what a number means without breaking the build.

**Why this one:** the budget gate fails closed, so a mistake costs one day's cap, not the month. Example caps:
classification 0.10 USD, research answer 0.05, answer eval 1.00.

**Alternatives:**
- Only the spend limit in the Anthropic Console: simpler, but it stops everything at once. We keep it as a backstop.
- Reserve budget before each call: better with many concurrent callers; today one call of overshoot is accepted.
- One-hour cache TTL (write costs 2x instead of 1.25x): better when calls are more than 5 minutes apart.

**Result:**
- One classification eval: 0.012 USD. One answer eval: 0.138 USD (answers 0.011, judge 0.127).
- How many tokens the cache actually served and what it saved: not measured. The saving is expected to be fractions
  of a cent; it was kept mainly to learn it.

**Known weakness:** a real bug: calls were priced by the model ID the provider echoed back. A dated ID had no price,
the exception fired *after* the paid call, and Kafka redelivery plus the sweep could pay for one item about 6 times.
Fixed by pricing the configured name and never throwing after a paid call (ADR 0019). A recording that fails now
leaves a paid call outside the budget.

**In production:** budgets per desk or user and per month, alerts before a cap is hit, prices from the invoice rather
than a hand-copied list, and reservations under concurrency (suggestion).

**Interview questions:**
1. *When is a prompt not cached?* When the prefix is under the model's minimum (512 tokens for Haiku 5.5): no error,
   just no cache. A test checks the classification prefix.
2. *Why put stable text first?* The cache matches a prefix. Anything variable early on breaks it.
3. *Why not batch production calls?* A batch can take up to an hour or more; the RM's question needs an answer now.
