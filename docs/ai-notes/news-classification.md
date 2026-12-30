# Structured output, few-shot and effort: news classification

**Problem:** news arrives as free text. The feed and the portfolio summary need three labels (sentiment, relevance,
event type) and the affected tickers. Parsing free text would break, and an invented ticker would reach the RM.

**What we use:** Claude Haiku 5.5, native structured output into a record (the API only lets the model produce JSON
that fits the schema), 5 synthetic few-shot examples in the system prompt, `effort: low`, `max-tokens: 1024`, prompt
`v2`. Code checks what the schema cannot (the ticker belongs to the item; an empty ticker list only with `LOW`),
asks once more, then stores `UNCLASSIFIED`.
Class: [LlmNewsClassifier](../../app/src/main/java/com/briefwise/news/infrastructure/ai/LlmNewsClassifier.java). ADRs:
[0012](../decisions/0012-news-classification-llm-call.md), [0014](../decisions/0014-classification-output-shape.md),
[0023](../decisions/0023-classification-prompt-v2-scope.md).

**Why this one:** native output means malformed JSON can only come from truncation or a refusal. Haiku was kept after
the first eval: sentiment macro F1 0.785 at 0.046 USD per 1,000 items (batch price), with no positive/negative swaps.

**Alternatives:**
- Schema as text in the prompt, then parse: works with any model; better when the provider cannot enforce a schema.
- Sonnet: better when the labels matter more than cost (20x the price). Its quality here was not measured.
- Examples picked per item by similarity: better when topics vary widely; needs an embedding call per item.

**Result** (258 labelled headlines, prompt v2):
- Macro F1: sentiment 0.809, relevance 0.657, event type 0.584. Unusable answers 1 of 258 (v1: 5).
- Cost 0.046 USD per 1,000 items at batch price; production pays about twice that.
- Latency: not measured. Effect of effort level or of removing the examples: not measured.

**Known weakness:** `PRODUCT` is predicted 47 times and is right for only 14 true cases (35 `OTHER` items became
`PRODUCT`). The one unusable answer is an item listed under `KO` that is really about Coca-Cola Consolidated
(`COKE`): the model named no ticker but said `MEDIUM`, which the code rejects.

**In production:** labels from real domain experts (today Claude drafted them and you spot-checked), a licensed news
feed, monitoring of the label mix over time, and a model contract that covers data residency (suggestion).

**Interview questions:**
1. *Does structured output make the answer correct?* No. It fixes the shape only. That is why code validates the
   values and an eval measures the labels.
2. *Why no temperature 0?* Haiku 5.5 does not take temperature; `effort` controls how much it thinks.
3. *Where do the few-shot examples come from?* Synthetic text. Never from the golden set (checked in code), and not
   real headlines, because the Finnhub licence forbids republishing and the prompts are committed.
