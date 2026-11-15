package com.briefwise.research.domain.model;

import java.util.Objects;

/**
 * One chunk to embed: where it sits ({@code itemId}, {@code ordinal} inside the section), the {@link ChunkHeader} and
 * the clean chunk text. The embedder builds the model input (document prefix + header + text); a snapshot embedder
 * finds the stored vector by position and checks the text.
 */
public record ChunkInput(String itemId, int ordinal, String header, String text) {

    public ChunkInput {
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(header, "header");
        if (ordinal < 0) {
            throw new IllegalArgumentException("ordinal must not be negative: " + ordinal);
        }
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("text must not be blank");
        }
    }

    /** The document text without the model prefix: header, a line break, the chunk. */
    public String headedText() {
        return header + "\n" + text;
    }
}
