package com.briefwise.research.infrastructure.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The answer eval's batches (ADR 0040). {@code feature}: the eval's own budget and generation log entries, for the
 * answers and the judge. After {@code max-wait} a batch is cancelled and the run fails; {@code cancel-wait} is how long
 * to wait for the cancelled batch to end so the billed requests are recorded. The judge: {@code judge-model} (priced in
 * {@code briefwise.aiops.pricing}), {@code judge-max-tokens}, {@code judge-effort}. The answers use production's model,
 * max tokens and effort ({@code briefwise.research.answer.*}).
 */
@Validated
@ConfigurationProperties("briefwise.research.eval.answer.batch")
record AnswerEvalBatchProperties(@DefaultValue("research-answer-eval") @NotBlank String feature,
                                 @DefaultValue("60m") @NotNull Duration maxWait,
                                 @DefaultValue("5m") @NotNull Duration cancelWait,
                                 @NotBlank String judgeModel,
                                 @DefaultValue("512") @Positive int judgeMaxTokens,
                                 @DefaultValue("low") @NotBlank String judgeEffort) {
}
