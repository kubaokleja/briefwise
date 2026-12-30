# LLM-as-judge and calibration: answer faithfulness

**Problem:** code can check that a quote and number exist, not that the claim means what the source says (wrong
period, invented cause, too wide a scope).

**What we use:** Claude Sonnet 5.5, `effort: low`, 512 max tokens, judge prompt `v1`, one call per kept claim in a
batch. It returns `SUPPORTED`, `PARTIAL` or `UNSUPPORTED` with a reason. Floors: SUPPORTED at least 0.90, UNSUPPORTED
at most 0.05; they gate only when the judge agrees with human labels (Cohen's kappa at least 0.6).
Classes: [AnthropicClaimJudge](../../app/src/main/java/com/briefwise/research/infrastructure/ai/AnthropicClaimJudge.java),
[JudgeAgreement](../../app/src/main/java/com/briefwise/research/domain/model/JudgeAgreement.java). Labels:
[calibration](../../evals/results/research-answer/calibration/labels.csv). ADR:
[0040](../decisions/0040-research-answer-eval.md).

**Why this one:** a different, stronger model than the answerer, to reduce self-preference bias. You labelled all 96
claims blind: agreement 0.948, chance agreement 0.820, **kappa 0.71**. All 5 disagreements were the judge saying
`PARTIAL` where you said `SUPPORTED`: stricter, never more lenient.

**Alternatives:**
- Haiku as judge: about 20 times cheaper, but it grades its own style. Not measured.
- A local entailment (NLI) model: free per run; a new dependency, no financial calibration.
- Human review of every claim: best quality, too slow to run on each change.

**Result:** SUPPORTED went 0.875 (answer prompt v1) to 0.903 (v2) to 0.934 (v3); v2 was rejected because it stopped
answering 2 questions. Judge cost 0.127 USD per run. Judge variance between runs: not measured.

**Known weakness:** kappa rests on 96 claims that are mostly `SUPPORTED` (hence the high chance agreement), from one
labeller, on one prompt version's answers. The reasons can be hard cases: for `msft-01` it marked a claim `PARTIAL`
because the source named a second driver (GitHub Copilot usage) that the claim left out.

**In production:** two or more labellers, re-calibration after any judge or model change and on a schedule, more
negative examples, and sampled judging of live answers (suggestion).

**Interview questions:**
1. *Why kappa and not just agreement?* With mostly "supported", two raters agree often by chance; kappa removes that.
2. *What if the judge model or prompt changes?* The run is not comparable and needs new labels.
3. *You found the floor was missed. What did you do?* Fixed the answer prompt. Never lower a floor after seeing a run.
