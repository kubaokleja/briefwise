package com.briefwise.research.domain.model;

/**
 * Chunk size rules (ADR 0027). {@code maxTokens}: target and maximum per chunk, header included;
 * {@code overlapTokens}: at most this many tokens of whole trailing sentences repeated at the start of the next chunk;
 * {@code minTailTokens}: a trailing remainder below this is merged into the previous chunk.
 */
public record ChunkingPolicy(int maxTokens, int overlapTokens, int minTailTokens) {

    /** Bumped when the splitting rules change; the parameters are added by {@link #version()}. */
    public static final String STRATEGY_VERSION = "chunks-1";

    public ChunkingPolicy {
        if (maxTokens <= 0) {
            throw new IllegalArgumentException("maxTokens must be positive: " + maxTokens);
        }
        if (overlapTokens < 0 || overlapTokens * 2 > maxTokens) {
            throw new IllegalArgumentException("overlapTokens must be between 0 and half of maxTokens: " + overlapTokens);
        }
        if (minTailTokens < 0 || minTailTokens > maxTokens) {
            throw new IllegalArgumentException("minTailTokens must be between 0 and maxTokens: " + minTailTokens);
        }
    }

    /** Stored with every chunk, e.g. {@code chunks-1/512-64-100}: a chunk with another version is stale. */
    public String version() {
        return STRATEGY_VERSION + "/" + maxTokens + "-" + overlapTokens + "-" + minTailTokens;
    }
}
