package com.briefwise.research.infrastructure.persistence;

import com.briefwise.research.domain.model.Embedding;

/**
 * pgvector's text form {@code [0.12,-0.5,...]}, bound with a {@code ?::vector} cast and read with
 * {@code embedding::text} (ADR 0030: no {@code com.pgvector} dependency). {@link Float#toString} gives the shortest
 * text that reads back as the same float, so a round trip through the database is exact.
 */
final class PgVectorText {

    private PgVectorText() {
    }

    static String format(Embedding embedding) {
        float[] values = embedding.values();
        StringBuilder text = new StringBuilder(values.length * 11 + 2).append('[');
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                text.append(',');
            }
            text.append(values[i]);
        }
        return text.append(']').toString();
    }

    static Embedding parse(String text) {
        if (text == null || text.length() < 3 || text.charAt(0) != '[' || text.charAt(text.length() - 1) != ']') {
            throw new IllegalStateException("Not a pgvector text value: " + text);
        }
        String[] parts = text.substring(1, text.length() - 1).split(",");
        float[] values = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            values[i] = Float.parseFloat(parts[i]);
        }
        return new Embedding(values);
    }
}
