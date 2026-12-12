package com.briefwise.research.domain.model;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * One progress step of a research answer (ADR 0039), reported while the answer is built. Steps only report progress:
 * no model text, so nothing unvalidated reaches the RM.
 *
 * @param elapsed time since the answer started
 * @param sources the source counts, only for {@link Stage#SOURCES_FOUND}
 */
public record AnswerStep(Stage stage, Duration elapsed, Optional<SourceCount> sources) {

    /** In order; a stage that does not happen is not reported (no sources: no {@code ANSWERING}). */
    public enum Stage { RETRIEVING, SOURCES_FOUND, ANSWERING, VALIDATING, COMPLIANCE }

    /** What the answer is built from: filing passages, news items and whether a daily move is included. */
    public record SourceCount(int filings, int news, boolean move) {}

    public AnswerStep {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(elapsed, "elapsed");
        Objects.requireNonNull(sources, "sources");
        if (sources.isPresent() != (stage == Stage.SOURCES_FOUND)) {
            throw new IllegalArgumentException("source counts belong to SOURCES_FOUND only, not " + stage);
        }
    }

    public static AnswerStep of(Stage stage, Duration elapsed) {
        return new AnswerStep(stage, elapsed, Optional.empty());
    }

    public static AnswerStep sourcesFound(SourceCount count, Duration elapsed) {
        return new AnswerStep(Stage.SOURCES_FOUND, elapsed, Optional.of(count));
    }
}
