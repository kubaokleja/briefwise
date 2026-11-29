package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.QueryEmbeddingKey;
import com.briefwise.research.domain.model.RecordedQueryEmbedding;
import java.util.List;
import java.util.Map;

/**
 * The committed query recordings of one embedding model (ADR 0029): {@code evals/replay/embeddings/{model}.jsonl}.
 * Read by the replay embedder, rewritten only by the explicit recording job.
 */
public interface QueryEmbeddingFixtures {

    /**
     * Every recording of {@code model}; empty if there is no file yet.
     *
     * @throws IllegalStateException on a malformed line, a duplicate key, a key that does not match its query, another
     *         model or another dimension than configured
     */
    Map<QueryEmbeddingKey, RecordedQueryEmbedding> read(String model);

    /** Replaces the file of {@code model} with {@code recordings}, in this order (atomic). */
    void write(String model, List<RecordedQueryEmbedding> recordings);
}
