package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.RetrievalEvalResult;

/**
 * Inbound port: the retrieval eval (ADR 0035). Cost 0: no LLM, and in the {@code eval} profile no embedding model
 * either (replayed query vectors). Implemented by a package-private service.
 */
public interface RetrievalEvals {

    /**
     * Searches every golden question in both modes (ANN and exact), scores it, writes the report and gates it
     * against the committed baseline.
     *
     * @throws IllegalStateException if no chunks are stored for the model, an anchor matches no chunk
     *         ({@link com.briefwise.research.domain.model.AnchorResolver.UnresolvedAnchorsException}) or the golden
     *         set is invalid
     * @throws com.briefwise.shared.domain.exception.ReplayMissException if a golden question was never recorded
     */
    RetrievalEvalResult evaluate();
}
