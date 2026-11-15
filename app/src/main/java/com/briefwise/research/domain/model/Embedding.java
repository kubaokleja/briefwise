package com.briefwise.research.domain.model;

import java.util.Arrays;

/**
 * An embedding vector: the text as a point in a space where similar meaning lies close together (ADR 0028:
 * 768 float32 dimensions from {@code nomic-embed-text}). Immutable: the array is copied in and out.
 */
public record Embedding(float[] values) {

    public Embedding {
        if (values == null || values.length == 0) {
            throw new IllegalArgumentException("an embedding needs at least one dimension");
        }
        values = values.clone();
        for (float v : values) {
            if (!Float.isFinite(v)) {
                throw new IllegalArgumentException("embedding values must be finite");
            }
        }
    }

    @Override
    public float[] values() {
        return values.clone();
    }

    public int dimensions() {
        return values.length;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Embedding e && Arrays.equals(values, e.values);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(values);
    }

    @Override
    public String toString() {
        return "Embedding[" + values.length + " dims]";
    }
}
