# Eval and regression gate: news classification

**Problem:** a prompt or model change can look fine on three examples and be worse overall.

**What we use:** 258 hand-labelled headlines (150 random, 108 oversampled), run through the production prompt, schema
and model with the Batch API. Macro F1 (every class counts equally), accuracy and confusion matrices for three
labels. Gate: sentiment macro F1 may drop at most 3 points below the committed
[baseline](../../evals/results/news-classification/baseline.json). Runs on `prompts/**` or `evals/**` changes.
The golden set is committed only encrypted (licence). A hash of its cases blocks comparing different sets.
Classes: [ClassificationEvalService](../../app/src/main/java/com/briefwise/news/application/ClassificationEvalService.java),
[RegressionGate](../../app/src/main/java/com/briefwise/news/domain/model/RegressionGate.java). ADRs: [0010](../decisions/0010-golden-set-labelling.md),
[0018](../decisions/0018-classification-eval.md), [0022](../decisions/0022-eval-baseline-comparability.md),
[0024](../decisions/0024-classification-prompt-v2-eval-result.md).

**Why this one:** only sentiment is gated because it has enough rows per class (19 negative is the smallest). Some
event types have 2 to 4 rows, where one case moves F1 by tens of points.

**Alternatives:**
- Accuracy: simple, but 201 of 258 are neutral, so "always neutral" would score 0.78.
- promptfoo: better reports, but it duplicates the prompt and has no Batch API (2x price).
- Gating all three labels: stricter, but false failures on tiny classes.

**Result:** baseline sentiment macro F1 0.809 (v1 was 0.785), so the next change must reach 0.779. One run costs
about 0.012 USD. Run-to-run spread: not measured.

**Known weakness:** one negative case moves sentiment macro F1 by about 1 to 2 points, so noise is close to the
3 point gate. In v2 random rows fell 5 points because of about three answers, while all rows rose 2.4. Labels drafted
by Claude may flatter a Claude model.

**In production:** more rare-class rows, two human labellers with agreement measured, a confidence interval on the
gate, and sampling of live traffic for drift (suggestion).

**Interview questions:**
1. *Why macro F1?* It shows whether rare classes work; accuracy hides them behind the majority.
2. *How do you stop overfitting the prompt to the eval?* Prompt wording comes from label definitions and synthetic
   examples, not from reading the eval's errors.
3. *What if the golden set changes?* The run is "not comparable" and fails until a new baseline is accepted on
   purpose. That flag cannot hide a regression on the same set.
