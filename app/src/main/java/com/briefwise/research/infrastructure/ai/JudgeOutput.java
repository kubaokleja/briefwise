package com.briefwise.research.infrastructure.ai;

import com.briefwise.research.domain.model.JudgeVerdict;
import com.briefwise.research.domain.model.JudgedClaim.Judgement;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/** The judge's structured output (ADR 0040): native structured output into this record, never free text. */
@JsonPropertyOrder({"verdict", "reason"})
record JudgeOutput(@JsonPropertyDescription("SUPPORTED, PARTIAL or UNSUPPORTED") JudgeVerdict verdict,
                   @JsonPropertyDescription("One sentence: what is supported or what is missing") String reason) {

    /** @throws IllegalArgumentException if a field is missing (unusable output) */
    Judgement toJudgement() {
        if (verdict == null || reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Incomplete judge output: " + this);
        }
        return new Judgement(verdict, reason.strip());
    }
}
