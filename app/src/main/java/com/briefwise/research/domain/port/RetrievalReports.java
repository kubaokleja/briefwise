package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.RetrievalBaseline;
import com.briefwise.research.domain.model.RetrievalGate;
import com.briefwise.research.domain.model.RetrievalReport;
import java.util.Optional;

/** Where retrieval eval reports go and the committed baseline comes from ({@code evals/results/research-retrieval/}). */
public interface RetrievalReports {

    /**
     * @throws IllegalStateException if {@code baseline.json} exists but cannot be read
     */
    Optional<RetrievalBaseline> baseline();

    /** Writes {@code latest.json} (baseline-compatible) and {@code latest.md} (summary, gate, misses). */
    void write(RetrievalReport report, RetrievalGate.Result gate);
}
