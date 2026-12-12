package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.Embedding;

/**
 * Embeds a search query (ADR 0028, 0029). The implementation adds the configured query prefix: the asymmetric
 * counterpart of the document prefix, so a question lands near the passages that answer it. Live Ollama in
 * {@code local} / {@code cloud}, recorded vectors ({@code replay}) in the eval, CI and demo.
 */
public interface QueryEmbedder {

    /** The embedding model; search only compares with chunks of this model. */
    String model();

    /** The query prefix the implementation puts before every query (part of the replay key). */
    String prefix();

    /** {@code true} if {@link #embed} calls the model; {@code false} for replay (and test fakes). */
    boolean live();

    /**
     * @throws com.briefwise.shared.domain.exception.ReplayMissException in replay mode, for a query never recorded
     * @throws com.briefwise.shared.domain.exception.UsageLimitExceededException if the budget of the feature is used up
     * @throws IllegalStateException if the model returns another dimension than configured
     */
    Embedding embed(String query);

    /**
     * Pre-check before a streamed answer starts (ADR 0039): a live embedder checks its budget; replay does nothing.
     *
     * @throws com.briefwise.shared.domain.exception.UsageLimitExceededException if the budget of the feature is used up
     */
    void ensureAvailable();
}
