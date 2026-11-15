package com.briefwise.research.domain.model;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * The vectors of one filing's chunks, in input order, and the run metrics of ADR 0028: input tokens as the model
 * counted them, model calls (batches) and the time spent in them. A snapshot load reports zero for all three.
 */
public record EmbeddedDocument(List<Embedding> vectors, int tokens, int batches, Duration latency) {

    public EmbeddedDocument {
        vectors = List.copyOf(vectors);
        Objects.requireNonNull(latency, "latency");
        if (tokens < 0 || batches < 0) {
            throw new IllegalArgumentException("tokens and batches must not be negative");
        }
    }
}
