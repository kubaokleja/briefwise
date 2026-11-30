package com.briefwise.research.domain.model;

import com.briefwise.research.domain.model.RetrievalCaseResult.Mode;
import com.briefwise.research.domain.model.RetrievalMetrics.Scores;
import java.util.List;
import java.util.Optional;
import java.util.function.ToDoubleFunction;

/**
 * The averages of one search method (ADR 0036), with query rewriting off or on (ADR 0037), in one filter mode
 * (ADR 0035): retrieval metrics over the answerable
 * cases (macro: every case weighs the same), ANN recall@5 over all cases, and the top-1 similarity of answerable vs unanswerable cases. If the
 * unanswerable top-1 similarities sit well below the answerable ones, a threshold can say "I don't know" before the
 * model is asked; if they overlap, it cannot.
 */
public record RetrievalSummary(SearchMode method, boolean rewrite, Mode mode, int answerableCases, int unanswerableCases,
                               double recallAt5, double hitAt5, double mrrAt10, double ndcgAt10, double annRecallAt5,
                               double meanTopSimilarityAnswerable, double minTopSimilarityAnswerable,
                               double meanTopSimilarityUnanswerable, double maxTopSimilarityUnanswerable) {

    public static RetrievalSummary of(SearchMode method, boolean rewrite, Mode mode,
                                      List<RetrievalCaseResult> results) {
        List<RetrievalCaseResult> inMode = results.stream()
                .filter(r -> r.method() == method && r.rewrite() == rewrite && r.mode() == mode)
                .toList();
        List<Scores> scores = inMode.stream().flatMap(r -> r.scores().stream()).toList();
        List<Double> answerableTop = inMode.stream().filter(r -> r.scores().isPresent())
                .flatMap(r -> r.topSimilarity().stream()).toList();
        List<Double> unanswerableTop = inMode.stream().filter(r -> r.scores().isEmpty())
                .flatMap(r -> r.topSimilarity().stream()).toList();
        return new RetrievalSummary(method, rewrite, mode, scores.size(), inMode.size() - scores.size(),
                mean(scores, Scores::recallAt5), mean(scores, Scores::hitAt5), mean(scores, Scores::reciprocalRank),
                mean(scores, Scores::ndcgAt10),
                inMode.stream().mapToDouble(RetrievalCaseResult::annRecallAt5).average().orElse(1),
                answerableTop.stream().mapToDouble(Double::doubleValue).average().orElse(0),
                answerableTop.stream().mapToDouble(Double::doubleValue).min().orElse(0),
                unanswerableTop.stream().mapToDouble(Double::doubleValue).average().orElse(0),
                unanswerableTop.stream().mapToDouble(Double::doubleValue).max().orElse(0));
    }

    private static double mean(List<Scores> scores, ToDoubleFunction<Scores> metric) {
        return scores.stream().mapToDouble(metric).average().orElse(0);
    }

    /** Never empty in a report; {@link Optional} only for a mode a caller asks about without results. */
    public static Optional<RetrievalSummary> find(List<RetrievalSummary> summaries, SearchMode method,
                                                  boolean rewrite, Mode mode) {
        return summaries.stream().filter(s -> s.method() == method && s.rewrite() == rewrite && s.mode() == mode)
                .findFirst();
    }

    /** {@code VECTOR} or {@code VECTOR+REWRITE}: the method and rewrite pair, as reports name it. */
    public String label() {
        return RetrievalReport.label(method, rewrite);
    }
}
