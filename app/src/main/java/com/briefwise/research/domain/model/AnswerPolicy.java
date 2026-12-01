package com.briefwise.research.domain.model;

import java.time.Duration;
import java.util.Objects;

/**
 * How a research answer gathers its sources and rates itself (ADR 0038): news items published within
 * {@code newsWindow} before now (at most {@link ResearchSources#MAX_NEWS}), and the confidence thresholds.
 */
public record AnswerPolicy(Duration newsWindow, ConfidencePolicy confidence) {

    /** The news query accepts at most 30 days. */
    public static final Duration MAX_NEWS_WINDOW = Duration.ofDays(30);

    public AnswerPolicy {
        Objects.requireNonNull(newsWindow, "newsWindow");
        Objects.requireNonNull(confidence, "confidence");
        if (newsWindow.isNegative() || newsWindow.isZero() || newsWindow.compareTo(MAX_NEWS_WINDOW) > 0) {
            throw new IllegalArgumentException("newsWindow must be positive and at most 30 days: " + newsWindow);
        }
    }
}
