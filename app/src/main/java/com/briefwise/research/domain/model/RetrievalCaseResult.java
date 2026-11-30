package com.briefwise.research.domain.model;

import com.briefwise.research.domain.model.RagGoldenCase.Kind;
import com.briefwise.research.domain.model.RetrievalMetrics.Scores;
import java.util.List;
import java.util.Optional;

/**
 * One golden case searched with one search {@code method} (ADR 0036), with query rewriting off or on
 * ({@code rewrite}, ADR 0037; {@code applied} says what it added and whether it fell back), in one filter mode.
 * {@code scores} is empty for an unanswerable case (no anchors: no recall);
 * {@code topSimilarity} is the similarity of the first hit (empty if nothing came back), the input for the slice 7
 * "I don't know" decision; {@code top5} is what came back, relevant hits marked, for the misses list.
 */
public record RetrievalCaseResult(String caseId, Kind kind, SearchMode method, boolean rewrite, Mode mode,
                                  String question, Optional<String> applied, Optional<Scores> scores,
                                  double annRecallAt5, Optional<Double> topSimilarity, List<Passage> top5) {

    /** {@code FILTERED}: the case's tickers as a filter (the UI filter, later query rewriting); gated (ADR 0035). */
    public enum Mode { UNFILTERED, FILTERED }

    /** A retrieved chunk, by its provenance; {@code relevant} if it contains one of the case's anchor spans. */
    public record Passage(String accessionNo, String itemId, int ordinal, double similarity, boolean relevant) {
    }

    public RetrievalCaseResult {
        applied = applied == null ? Optional.empty() : applied;
        top5 = List.copyOf(top5);
    }

    public boolean missed() {
        return scores.map(s -> s.recallAt5() < 1).orElse(false);
    }
}
