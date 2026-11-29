package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.QueryRecordingSummary;

/**
 * Inbound port: records the query embeddings of the golden-set questions with the live model (ADR 0029). Run
 * explicitly ({@code record-query-embeddings} job, local Ollama), never in a test. Implemented by a package-private
 * service.
 */
public interface QueryRecording {

    /**
     * Embeds every golden question that has no recording yet and rewrites the fixture file in golden-set order;
     * existing recordings are kept as they are, recordings of removed questions are dropped.
     *
     * @throws IllegalStateException if the query provider is not the live model (a replay recorder would only copy
     *         itself), or the golden set or fixture file is invalid
     */
    QueryRecordingSummary recordGoldenQueries();
}
