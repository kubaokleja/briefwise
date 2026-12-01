package com.briefwise.research.infrastructure.ai;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * {@code briefwise.research.answer.*} for the answer model call (ADR 0038). {@code feature} keys the budget and the
 * generation log. {@code max-tokens} covers adaptive thinking plus up to {@code max-claims} claims of JSON.
 * {@code effort} applies to Anthropic only. {@code max-attempts}: the first call plus re-asks after structurally
 * invalid output. The model is the chat model's ({@code spring.ai.<provider>.chat.model}).
 */
@Validated
@ConfigurationProperties("briefwise.research.answer")
record ResearchAnswerProperties(@DefaultValue("research-answer") @NotBlank String feature,
                                @DefaultValue("2048") @Positive int maxTokens,
                                @DefaultValue("low") @NotBlank String effort,
                                @DefaultValue("2") @Positive @Max(3) int maxAttempts,
                                @DefaultValue("6") @Positive int maxClaims) {
}
