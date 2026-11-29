package com.briefwise.research.domain.model;

import com.briefwise.research.domain.model.RetrievalCaseResult.Mode;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * One retrieval eval run (ADR 0035): what was measured (model, chunker version, query provider {@code replay} or
 * {@code live}, golden fingerprint), the summary of both modes and every case result. Only a {@code replay} run is
 * deterministic: live Ollama vectors may differ in the last bits between versions and CPUs.
 */
public record RetrievalReport(String model, String chunkerVersion, String queryProvider, RagGoldenFingerprint golden,
                              Instant ranAt, List<RetrievalSummary> summaries, List<RetrievalCaseResult> cases) {

    public RetrievalReport {
        summaries = List.copyOf(summaries);
        cases = List.copyOf(cases);
    }

    public static RetrievalReport of(String model, String chunkerVersion, String queryProvider,
                                     RagGoldenFingerprint golden, Instant ranAt, List<RetrievalCaseResult> cases) {
        List<RetrievalSummary> summaries = Arrays.stream(Mode.values())
                .map(mode -> RetrievalSummary.of(mode, cases)).toList();
        return new RetrievalReport(model, chunkerVersion, queryProvider, golden, ranAt, summaries, cases);
    }

    public RetrievalSummary summary(Mode mode) {
        return RetrievalSummary.find(summaries, mode)
                .orElseThrow(() -> new IllegalStateException("no summary for " + mode));
    }

    public RetrievalBaseline asBaseline() {
        return new RetrievalBaseline(model, chunkerVersion, queryProvider, golden,
                summary(Mode.FILTERED).recallAt5(), summary(Mode.UNFILTERED).recallAt5(),
                summary(Mode.FILTERED).mrrAt10());
    }

    /** Answerable cases that missed an anchor in the top 5, in this mode. */
    public List<RetrievalCaseResult> misses(Mode mode) {
        return cases.stream().filter(c -> c.mode() == mode && c.missed()).toList();
    }
}
