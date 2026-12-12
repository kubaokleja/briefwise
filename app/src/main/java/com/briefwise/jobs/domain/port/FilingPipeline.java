package com.briefwise.jobs.domain.port;

import com.briefwise.jobs.domain.model.EvalResult;
import java.util.Map;

/** Outbound port: the research context's filing ingest and RAG eval steps, as the research jobs run them. */
public interface FilingPipeline {

    /**
     * Ingests the filings of every held company. Counts per outcome, {@code attempted} (filings plus company listings
     * tried) and {@code failed} (how many of them failed).
     *
     * @throws IllegalStateException if the filing source is misconfigured or a snapshot file was edited
     */
    Map<String, Object> ingestHeld();

    /**
     * Records the query embeddings of the RAG golden set with the live model (ADR 0029): {@code model},
     * {@code questions}, {@code embedded}, {@code kept}, {@code dropped}.
     *
     * @throws IllegalStateException if the query provider is not the live model or a file is invalid
     */
    Map<String, Object> recordQueryEmbeddings();

    /**
     * The retrieval eval (ADR 0035): passed only for {@code NO_BASELINE}, {@code PASSED} or
     * {@code BASELINE_ACCEPTED}; the figures are the headline metrics.
     *
     * @throws IllegalStateException if nothing is ingested, an anchor matches no chunk or a file is invalid
     */
    EvalResult evaluateRetrieval();

    /**
     * The answer eval (ADR 0040): passed only for {@code NO_BASELINE}, {@code PASSED} or {@code BASELINE_ACCEPTED}.
     *
     * @throws IllegalStateException if nothing is ingested, an anchor matches no chunk, or a batch was refused or
     *                               did not complete
     */
    EvalResult evaluateAnswers();
}
