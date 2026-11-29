package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.RagGoldenCase;
import java.util.List;

/** The RAG golden set (ADR 0034), read from {@code evals/rag_golden.json}. */
public interface RagGoldenSet {

    /**
     * @throws IllegalStateException if the file is missing, malformed or of another format version
     */
    List<RagGoldenCase> load();
}
