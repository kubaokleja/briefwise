package com.briefwise.research.domain.model;

/**
 * Search settings (ADR 0036, 0037): the mode used when a caller names none, how many candidates each side
 * contributes to a hybrid search, the reciprocal-rank-fusion constant {@code k} and whether queries are rewritten
 * ({@link QueryRewriter}). Candidates must cover the largest top-k, or fusion could return fewer hits than a single
 * side.
 */
public record SearchPolicy(SearchMode defaultMode, int candidates, int rrfK, boolean rewrite) {

    /** Without query rewriting. */
    public SearchPolicy(SearchMode defaultMode, int candidates, int rrfK) {
        this(defaultMode, candidates, rrfK, false);
    }

    public SearchPolicy {
        if (defaultMode == null) {
            throw new IllegalArgumentException("defaultMode must be set");
        }
        if (candidates < SearchQuery.MAX_TOP_K) {
            throw new IllegalArgumentException("candidates must be at least " + SearchQuery.MAX_TOP_K + ": "
                    + candidates);
        }
        if (rrfK < 1) {
            throw new IllegalArgumentException("rrfK must be positive: " + rrfK);
        }
    }
}
