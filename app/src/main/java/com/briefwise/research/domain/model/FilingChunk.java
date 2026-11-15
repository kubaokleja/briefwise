package com.briefwise.research.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * One stored chunk of a section (ADR 0027, 0030): its place ({@code ordinal} inside the section), the clean text a
 * citation quotes, the token count of that text and its embedding.
 */
public record FilingChunk(UUID id, UUID sectionId, int ordinal, String text, int tokenCount, Embedding embedding) {

    public FilingChunk {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(sectionId, "sectionId");
        Objects.requireNonNull(embedding, "embedding");
        if (ordinal < 0) {
            throw new IllegalArgumentException("ordinal must not be negative: " + ordinal);
        }
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("text must not be blank");
        }
        if (tokenCount <= 0) {
            throw new IllegalArgumentException("tokenCount must be positive: " + tokenCount);
        }
    }
}
