package com.briefwise.research.domain.model;

import java.time.Duration;
import java.util.Objects;

/**
 * What chunking did for one filing: the chunks it has now, whether they were rebuilt in this run, and the embedding
 * metrics of ADR 0028 (model tokens, model calls, time in them; zero when nothing was embedded or vectors came from
 * the snapshot).
 */
public record ChunkingOutcome(int chunks, boolean rebuilt, int embeddedTokens, int embeddingBatches,
                              Duration embeddingLatency) {

    public ChunkingOutcome {
        Objects.requireNonNull(embeddingLatency, "embeddingLatency");
        if (chunks < 0 || embeddedTokens < 0 || embeddingBatches < 0) {
            throw new IllegalArgumentException("chunk and embedding counts must not be negative");
        }
    }

    /** The stored chunks were current and kept. */
    public static ChunkingOutcome kept(int chunks) {
        return new ChunkingOutcome(chunks, false, 0, 0, Duration.ZERO);
    }
}
