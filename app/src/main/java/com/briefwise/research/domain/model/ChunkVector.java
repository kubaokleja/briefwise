package com.briefwise.research.domain.model;

import java.util.Objects;

/** A stored chunk as the vector snapshot sees it (ADR 0029): its position, its text and its vector. */
public record ChunkVector(AccessionNo accessionNo, String itemId, int ordinal, String text, Embedding embedding) {

    public ChunkVector {
        Objects.requireNonNull(accessionNo, "accessionNo");
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(embedding, "embedding");
    }
}
