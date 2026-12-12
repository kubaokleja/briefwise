package com.briefwise.research.domain.model;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * One kept claim for the faithfulness judge (ADR 0040): the claim, the quote the writer gave and the passages it
 * cites, exactly as the answer model saw them. No question: the judge rates support, not relevance.
 *
 * @param key      {@link JudgedClaim#key}
 * @param answerId the eval answer the claim belongs to (the generation log subject)
 */
public record ClaimJudgeRequest(String key, UUID answerId, String claim, String quote, List<ResearchSource> cited) {

    public ClaimJudgeRequest {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(answerId, "answerId");
        Objects.requireNonNull(claim, "claim");
        Objects.requireNonNull(quote, "quote");
        cited = List.copyOf(cited);
        if (cited.isEmpty()) {
            throw new IllegalArgumentException(key + ": a kept claim cites at least one source");
        }
    }
}
