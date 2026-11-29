package com.briefwise.research.domain.model;

/**
 * One recorded query vector (ADR 0029): what {@code evals/replay/embeddings/{model}.jsonl} holds per line. The key is
 * recomputed from model, prefix and query, so an edited line cannot answer for another question.
 */
public record RecordedQueryEmbedding(QueryEmbeddingKey key, String model, String prefix, String query,
                                     Embedding vector) {

    public RecordedQueryEmbedding {
        if (key == null || vector == null) {
            throw new IllegalArgumentException("key and vector must not be null");
        }
        if (!QueryEmbeddingKey.of(model, prefix, query).equals(key)) {
            throw new IllegalArgumentException("key does not match model, prefix and query: " + query);
        }
    }

    public static RecordedQueryEmbedding of(String model, String prefix, String query, Embedding vector) {
        return new RecordedQueryEmbedding(QueryEmbeddingKey.of(model, prefix, query), model, prefix, query, vector);
    }
}
