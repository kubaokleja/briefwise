package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.ChunkInput;
import com.briefwise.research.domain.model.EmbeddedDocument;
import java.util.List;

/**
 * Outbound port: vectors for the chunks of one filing (ADR 0028, 0029). Live from the embedding model (Ollama, in
 * batches) or from the committed vector snapshot; a feature-hashing fake in tests.
 */
public interface DocumentEmbedder {

    /** The configured model, stored with every chunk ({@code embedding_model}); vectors of two models never mix. */
    String model();

    /**
     * @return one vector per chunk, in input order
     * @throws IllegalStateException if the model returns another dimension, or the snapshot has no vector for a
     *         chunk or one for another text: every following filing would fail the same way
     */
    EmbeddedDocument embed(AccessionNo accessionNo, List<ChunkInput> chunks);
}
