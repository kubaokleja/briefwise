package com.briefwise.research.infrastructure.ai;

import com.briefwise.research.domain.model.ClaimDraft;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.util.List;

/**
 * The model's answer; {@code BeanOutputConverter} turns this record into the JSON schema the provider enforces
 * (native structured output). Only the structure is checked here (a re-ask is worth it for that); whether a claim is
 * supported by its sources is the domain validator's job, and a failing claim is dropped, not re-asked (ADR 0038).
 */
record AnswerOutput(@JsonPropertyDescription("Up to 6 claims, most important first; an empty list when the sources "
        + "do not answer the question") List<ClaimOutput> claims) {

    @JsonPropertyOrder({"text", "sourceIds", "quote"})
    record ClaimOutput(@JsonPropertyDescription("One neutral sentence stating a fact from the cited sources")
                       String text,
                       @JsonPropertyDescription("Ids of the sources this claim relies on, copied exactly, e.g. F2")
                       List<String> sourceIds,
                       @JsonPropertyDescription("5 to 25 words copied word for word from one of the cited sources")
                       String quote) {}

    /**
     * @throws IllegalArgumentException if the claims list is missing, has a null entry or more than
     *                                  {@code maxClaims} claims (invalid output: re-ask, then fallback)
     */
    List<ClaimDraft> toDrafts(int maxClaims) {
        if (claims == null) {
            throw new IllegalArgumentException("No claims list in " + this);
        }
        if (claims.size() > maxClaims) {
            throw new IllegalArgumentException(claims.size() + " claims, at most " + maxClaims + " allowed");
        }
        if (claims.stream().anyMatch(c -> c == null)) {
            throw new IllegalArgumentException("A null claim in " + this);
        }
        return claims.stream().map(c -> new ClaimDraft(c.text(), c.sourceIds(), c.quote())).toList();
    }
}
