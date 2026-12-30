package com.briefwise.jobs.domain.model;

import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * Jobs that can be run on demand, by the in-app scheduler or by the job runner (DESIGN 13.2). The id is the key in
 * {@code briefwise.jobs.<id>} and the value of {@code --briefwise.job}. {@code news-ingest}: ingest, publish, (runner:
 * wait until consumed), sweep, portfolio summaries. {@code news-classify}: the sweep alone.
 * {@code price-import}: replace stored price history with the downloaded one (ADR 0043).
 * {@code news-classification-eval}: the classification eval against the golden set (ADR 0018); never scheduled.
 * {@code filing-ingest}: SEC filings of the held companies (ADR 0025, 0026); admin endpoint and runner only.
 * {@code record-query-embeddings}: query vectors of the RAG golden set with the live model (ADR 0029); local only.
 * {@code research-retrieval-eval}: the retrieval eval and its gate (ADR 0035); {@code rag-eval.yml} or "run now".
 * {@code research-answer-eval}: the end-to-end answer eval and its gate (ADR 0040), paid (Batch API); never scheduled.
 * {@code risk-alerts}: apply the alert rules to the newest quant batch (ADR 0048).
 * All three share the lock group {@code research-eval}: the evals read the recordings the other job writes.
 */
public enum JobName {
    PRICE_IMPORT("price-import", "price-import"),
    NEWS_INGEST("news-ingest", "news-pipeline"),
    NEWS_CLASSIFY("news-classify", "news-pipeline"),
    NEWS_CLASSIFICATION_EVAL("news-classification-eval", "news-classification-eval"),
    FILING_INGEST("filing-ingest", "filing-ingest"),
    RECORD_QUERY_EMBEDDINGS("record-query-embeddings", "research-eval"),
    RESEARCH_RETRIEVAL_EVAL("research-retrieval-eval", "research-eval"),
    RESEARCH_ANSWER_EVAL("research-answer-eval", "research-eval"),
    RISK_ALERTS("risk-alerts", "risk-alerts");

    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9-]{0,63}");

    private final String id;
    private final String lockGroup;

    JobName(String id, String lockGroup) {
        this.id = id;
        this.lockGroup = lockGroup;
    }

    public String id() {
        return id;
    }

    /**
     * Jobs in the same group never run at the same time: {@code news-ingest} and {@code news-classify} both sweep,
     * and two sweeps would pick the same items and count their attempts twice.
     */
    public String lockGroup() {
        return lockGroup;
    }

    /**
     * @throws IllegalArgumentException if {@code id} is not a well-formed job id (lower case, digits, hyphens)
     * @throws UnknownJobException if no job has this id
     */
    public static JobName fromId(String id) {
        if (id == null || !ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Not a job id (lower case letters, digits, hyphens): " + id);
        }
        return Arrays.stream(values()).filter(job -> job.id.equals(id)).findFirst()
                .orElseThrow(() -> new UnknownJobException(id));
    }
}
