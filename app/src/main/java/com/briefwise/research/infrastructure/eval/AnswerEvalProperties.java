package com.briefwise.research.infrastructure.eval;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The answer eval gate and files (ADR 0040). The floors were fixed before the first run; change them only through a
 * new ADR, never after seeing a run. {@code accept-new-baseline} only turns {@code NOT_COMPARABLE} into
 * {@code BASELINE_ACCEPTED} when the floors are met; it never hides a missed floor or a regression.
 */
@Validated
@ConfigurationProperties("briefwise.research.eval.answer")
record AnswerEvalProperties(@DefaultValue("../evals/results/research-answer") @NotBlank String resultsDir,
                            @DefaultValue("0.85") @DecimalMin("0") @DecimalMax("1") double minDontKnowAccuracy,
                            @DefaultValue("0.80") @DecimalMin("0") @DecimalMax("1") double minAnsweredAnchorRetrieved,
                            @DefaultValue("0.90") @DecimalMin("0") @DecimalMax("1") double minSupported,
                            @DefaultValue("0.05") @DecimalMin("0") @DecimalMax("1") double maxUnsupported,
                            @DefaultValue("0") @PositiveOrZero int maxComplianceRefusals,
                            @DefaultValue("5.0") @PositiveOrZero double maxDropPoints,
                            @DefaultValue("false") boolean acceptNewBaseline) {
}
