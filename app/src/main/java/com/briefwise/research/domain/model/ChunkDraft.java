package com.briefwise.research.domain.model;

/** One chunk as the {@link Chunker} cuts it: the passage and its token count (body only, without the header). */
public record ChunkDraft(String text, int tokens) {

    public ChunkDraft {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("chunk text must not be blank");
        }
        if (tokens <= 0) {
            throw new IllegalArgumentException("tokens must be positive: " + tokens);
        }
    }
}
