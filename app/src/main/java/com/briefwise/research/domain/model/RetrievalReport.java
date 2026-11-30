package com.briefwise.research.domain.model;

import com.briefwise.research.domain.model.RetrievalCaseResult.Mode;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * One retrieval eval run (ADR 0035, 0036): what was measured (model, chunker version, query provider {@code replay}
 * or {@code live}, golden fingerprint), the gated search {@code method} and {@code rewrite} setting (the configured
 * ones, ADR 0036, 0037), the summaries of every method with rewriting off and on in both filter modes and every case
 * result. Only a {@code replay} run is deterministic: live Ollama
 * vectors may differ in the last bits between versions and CPUs.
 */
public record RetrievalReport(String model, String chunkerVersion, String queryProvider, SearchMode method,
                              boolean rewrite, RagGoldenFingerprint golden, Instant ranAt, List<RetrievalSummary> summaries,
                              List<RetrievalCaseResult> cases) {

    public RetrievalReport {
        summaries = List.copyOf(summaries);
        cases = List.copyOf(cases);
    }

    public static RetrievalReport of(String model, String chunkerVersion, String queryProvider, SearchMode method,
                                     boolean rewrite, RagGoldenFingerprint golden, Instant ranAt,
                                     List<RetrievalCaseResult> cases) {
        List<RetrievalSummary> summaries = cases.stream()
                .map(r -> new Pipeline(r.method(), r.rewrite())).distinct()
                .sorted(Comparator.comparing(Pipeline::method).thenComparing(Pipeline::rewrite))
                .flatMap(p -> Arrays.stream(Mode.values())
                        .map(mode -> RetrievalSummary.of(p.method(), p.rewrite(), mode, cases)))
                .toList();
        return new RetrievalReport(model, chunkerVersion, queryProvider, method, rewrite, golden, ranAt, summaries,
                cases);
    }

    private record Pipeline(SearchMode method, boolean rewrite) {
    }

    /** {@code VECTOR} or {@code VECTOR+REWRITE}. */
    public static String label(SearchMode method, boolean rewrite) {
        return method.name() + (rewrite ? "+REWRITE" : "");
    }

    /** The gated method and rewrite pair. */
    public String label() {
        return label(method, rewrite);
    }

    /** The gated method's summary. */
    public RetrievalSummary summary(Mode mode) {
        return summary(method, rewrite, mode);
    }

    public RetrievalSummary summary(SearchMode searchMode, boolean withRewrite, Mode mode) {
        return RetrievalSummary.find(summaries, searchMode, withRewrite, mode)
                .orElseThrow(() -> new IllegalStateException("no summary for " + label(searchMode, withRewrite)
                        + " " + mode));
    }

    /** Both filter modes of the gated method. */
    public List<RetrievalSummary> gatedSummaries() {
        return summaries.stream().filter(s -> s.method() == method && s.rewrite() == rewrite).toList();
    }

    public RetrievalBaseline asBaseline() {
        return new RetrievalBaseline(model, chunkerVersion, queryProvider, method, rewrite, golden,
                summary(Mode.FILTERED).recallAt5(), summary(Mode.UNFILTERED).recallAt5(),
                summary(Mode.FILTERED).mrrAt10());
    }

    /** The gated method's case results. */
    public List<RetrievalCaseResult> gatedCases() {
        return cases.stream().filter(c -> c.method() == method && c.rewrite() == rewrite).toList();
    }

    /** Answerable cases of the gated method that missed an anchor in the top 5, in this mode. */
    public List<RetrievalCaseResult> misses(Mode mode) {
        return gatedCases().stream().filter(c -> c.mode() == mode && c.missed()).toList();
    }
}
