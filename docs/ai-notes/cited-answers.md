# Cited answers, claim validation and "I don't know": the research question

**Problem:** a model can state a plausible number or cause that is in no source, and the RM might repeat it.

**What we use:** Haiku 5.5, `effort: low`, prompt `v3`, structured output as claims, each with source ids and a
verbatim quote. Code drops a claim if a source id was not supplied, the quote is under 12 characters or not in the
source, or a number is not in the source. No claims left means "I don't know". Forecast and advice questions are
refused before any call. Confidence is computed from the share of claims kept and the top similarity, not reported by
the model. Classes: [AnswerValidator](../../app/src/main/java/com/briefwise/research/domain/model/AnswerValidator.java),
[ConfidencePolicy](../../app/src/main/java/com/briefwise/research/domain/model/ConfidencePolicy.java),
[LlmResearchAnswerer](../../app/src/main/java/com/briefwise/research/infrastructure/ai/LlmResearchAnswerer.java). ADRs:
[0038](../decisions/0038-research-cited-answer.md), [0040](../decisions/0040-research-answer-eval.md).

**Why this one:** made-up ids, quotes and numbers are stopped by code, which is free and repeatable. Haiku costs
about 0.001 USD per answer; Sonnet about 18 times more.

**Alternatives:**
- Trust the model and just ask it to cite: simpler; fine for brainstorming, not for client-facing facts.
- Reject the whole answer if any claim fails: safer, more refusals. Better for text sent to clients.
- The provider's built-in citations feature: less code; not tried.

**Result** ([latest](../../evals/results/research-answer/latest.md), 45 questions): 7 of 7 unanswerable abstained;
24 of 25 answered when the right passage was retrieved; 28 of 38 answerable answered overall; 91 of 97 claims kept;
judge found 93.4% supported. The answers cost 0.011 USD (batch price). Latency: not measured.

**Known weakness:** passing the code checks does not mean true. In case `multi-03` the claim "Azure revenue increased
43% for the fiscal year" had a real quote and a real number, but 43% was a fourth-quarter figure. The judge marked it
`UNSUPPORTED`. In production no judge runs on answers, so it would reach the RM. Most "I don't know" replies are
retrieval misses, not model caution.

**In production:** check period and entity as structured fields, run a judge on live answers or sample them, and
collect RM feedback per claim (suggestion).

**Interview questions:**
1. *Why demand verbatim quotes?* Code can check them; it cannot check a paraphrase.
2. *Why not ask the model for confidence?* Self-reported confidence is not calibrated.
3. *What reaches the model as sources?* Up to 5 filing passages, up to 3 news items and the daily move, each with an
   id. The eval covers filings only.
