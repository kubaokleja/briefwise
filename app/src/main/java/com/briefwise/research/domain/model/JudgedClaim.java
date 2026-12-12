package com.briefwise.research.domain.model;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A kept claim of an eval answer and the judge's verdict on it (ADR 0040). {@code key} identifies the claim across
 * the judge batch and the calibration sheet ({@code caseId#index}); {@code cited} is the text of the cited passages,
 * as the judge saw it (public filing text, for the calibration sheet). No judgement: the judge request failed or its
 * output was unusable; the claim still counts in the denominators, so a failing judge cannot raise the scores.
 */
public record JudgedClaim(String key, String text, List<String> sourceIds, String quote, String cited,
                          Optional<Judgement> judgement) {

    public record Judgement(JudgeVerdict verdict, String reason) {

        public Judgement {
            Objects.requireNonNull(verdict, "verdict");
            Objects.requireNonNull(reason, "reason");
        }
    }

    public JudgedClaim {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(text, "text");
        sourceIds = List.copyOf(sourceIds);
        Objects.requireNonNull(quote, "quote");
        Objects.requireNonNull(cited, "cited");
        Objects.requireNonNull(judgement, "judgement");
    }

    public static String key(String caseId, int index) {
        return caseId + "#" + index;
    }

    public boolean is(JudgeVerdict verdict) {
        return judgement.map(j -> j.verdict() == verdict).orElse(false);
    }
}
