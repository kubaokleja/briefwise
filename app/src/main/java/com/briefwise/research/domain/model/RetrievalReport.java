package com.briefwise.research.domain.model;

import com.briefwise.research.domain.model.RetrievalCaseResult.Mode;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * One retrieval eval run (ADR 0035, 0036): what was measured (model, chunker version, query provider {@code replay}
 * or {@code live}, golden fingerprint), the gated search {@code method} (the configured default), the summaries of
 * every method in both filter modes and every case result. Only a {@code replay} run is deterministic: live Ollama
 * vectors may differ in the last bits between versions and CPUs.
 */
public record RetrievalReport(String model, String chunkerVersion, String queryProvider, SearchMode method,
                              RagGoldenFingerprint golden, Instant ranAt, List<RetrievalSummary> summaries,
                              List<RetrievalCaseResult> cases) {

    public RetrievalReport {
        summaries = List.copyOf(summaries);
        cases = List.copyOf(cases);
    }

    public static RetrievalReport of(String model, String chunkerVersion, String queryProvider, SearchMode method,
                                     RagGoldenFingerprint golden, Instant ranAt, List<RetrievalCaseResult> cases) {
        List<SearchMode> methods = cases.stream().map(RetrievalCaseResult::method).distinct().sorted().toList();
        List<RetrievalSummary> summaries = methods.stream()
                .flatMap(m -> Arrays.stream(Mode.values()).map(mode -> RetrievalSummary.of(m, mode, cases)))
                .toList();
        return new RetrievalReport(model, chunkerVersion, queryProvider, method, golden, ranAt, summaries, cases);
    }

    /** The gated method's summary. */
    public RetrievalSummary summary(Mode mode) {
        return summary(method, mode);
    }

    public RetrievalSummary summary(SearchMode searchMode, Mode mode) {
        return RetrievalSummary.find(summaries, searchMode, mode)
                .orElseThrow(() -> new IllegalStateException("no summary for " + searchMode + " " + mode));
    }

    /** Both filter modes of the gated method. */
    public List<RetrievalSummary> gatedSummaries() {
        return summaries.stream().filter(s -> s.method() == method).toList();
    }

    public RetrievalBaseline asBaseline() {
        return new RetrievalBaseline(model, chunkerVersion, queryProvider, method, golden,
                summary(Mode.FILTERED).recallAt5(), summary(Mode.UNFILTERED).recallAt5(),
                summary(Mode.FILTERED).mrrAt10());
    }

    /** The gated method's case results. */
    public List<RetrievalCaseResult> gatedCases() {
        return cases.stream().filter(c -> c.method() == method).toList();
    }

    /** Answerable cases of the gated method that missed an anchor in the top 5, in this mode. */
    public List<RetrievalCaseResult> misses(Mode mode) {
        return gatedCases().stream().filter(c -> c.mode() == mode && c.missed()).toList();
    }
}
