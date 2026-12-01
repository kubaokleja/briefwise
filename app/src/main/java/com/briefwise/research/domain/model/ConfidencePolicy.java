package com.briefwise.research.domain.model;

import java.util.OptionalDouble;

/**
 * Derives {@link Confidence} from two signals the system measures itself (ADR 0038, A3): the share of the model's
 * claims that survived validation, and the best retrieval similarity among the filing passages. A model's own
 * confidence is not used: it is poorly calibrated, and a fluent wrong answer reports itself as certain.
 *
 * <ul>
 *   <li>{@code HIGH}: at least {@link #HIGH_KEPT_SHARE} of the claims kept and the top similarity at least
 *       {@code highSimilarity}.</li>
 *   <li>{@code LOW}: under {@link #LOW_KEPT_SHARE} kept, or the top similarity under {@code lowSimilarity}.</li>
 *   <li>{@code MEDIUM}: otherwise, including an answer with no filing passages (only news and the move): without a
 *       retrieval signal it is never {@code HIGH}.</li>
 * </ul>
 *
 * The similarity thresholds come from config, set from the retrieval eval's answerable vs unanswerable top-1
 * similarities.
 */
public record ConfidencePolicy(double highSimilarity, double lowSimilarity) {

    public static final double HIGH_KEPT_SHARE = 0.8;
    public static final double LOW_KEPT_SHARE = 0.5;

    public ConfidencePolicy {
        if (lowSimilarity < 0 || highSimilarity > 1 || lowSimilarity > highSimilarity) {
            throw new IllegalArgumentException("Need 0 <= lowSimilarity <= highSimilarity <= 1: " + lowSimilarity
                    + ", " + highSimilarity);
        }
    }

    /**
     * @param kept  claims that passed validation, at least 1 (no kept claim means no answer, so no confidence)
     * @param total claims the model wrote
     * @throws IllegalArgumentException if {@code kept} is not between 1 and {@code total}
     */
    public Confidence assess(int kept, int total, OptionalDouble topSimilarity) {
        if (kept < 1 || kept > total) {
            throw new IllegalArgumentException("kept must be between 1 and total: " + kept + " of " + total);
        }
        double share = (double) kept / total;
        if (share < LOW_KEPT_SHARE || (topSimilarity.isPresent() && topSimilarity.getAsDouble() < lowSimilarity)) {
            return Confidence.LOW;
        }
        if (share >= HIGH_KEPT_SHARE && topSimilarity.isPresent() && topSimilarity.getAsDouble() >= highSimilarity) {
            return Confidence.HIGH;
        }
        return Confidence.MEDIUM;
    }
}
