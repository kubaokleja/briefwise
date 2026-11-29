package com.briefwise.research.domain.model;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Retrieval metrics of one query (ADR 0035), from the ranked chunk ids and the case's relevance groups: one group per
 * company, holding the chunks of all its alternative anchors (ADR 0034 update; {@link AnchorResolver#groups}).
 * <ul>
 *   <li><b>recall@5</b>: share of the groups found in the top 5 (a group is found if any of its chunks is there).
 *       The gated metric. With one company it equals hit@5; a multi-ticker case needs every company covered.</li>
 *   <li><b>hit@5</b>: 1 if any group is found in the top 5, else 0.</li>
 *   <li><b>reciprocal rank</b> (MRR@10 when averaged): 1 / rank of the first relevant chunk in the top 10, 0 if none.
 *       Rewards putting an answer first, which matters when only a few passages reach the prompt.</li>
 *   <li><b>nDCG@10</b>, binary relevance: each group earns 1 / log2(rank + 1) at the first rank where one of its
 *       chunks appears (a second chunk of the same group earns nothing), divided by the best possible score (all
 *       groups at the top ranks).</li>
 * </ul>
 */
public final class RetrievalMetrics {

    public static final int RECALL_K = 5;
    public static final int RANK_K = 10;

    private RetrievalMetrics() {
    }

    public record Scores(double recallAt5, double hitAt5, double reciprocalRank, double ndcgAt10) {
    }

    /**
     * @param ranked retrieved chunk ids, best first (at least the top 10 when that many exist)
     * @param anchors per anchor, the chunk ids that contain its span; not empty
     */
    public static Scores score(List<UUID> ranked, List<Set<UUID>> anchors) {
        if (anchors.isEmpty()) {
            throw new IllegalArgumentException("an answerable case needs at least one anchor");
        }
        List<UUID> top5 = ranked.subList(0, Math.min(RECALL_K, ranked.size()));
        long found = anchors.stream().filter(ids -> top5.stream().anyMatch(ids::contains)).count();
        double recall = (double) found / anchors.size();

        double reciprocalRank = 0;
        double dcg = 0;
        Set<Integer> credited = new HashSet<>();
        int depth = Math.min(RANK_K, ranked.size());
        for (int i = 0; i < depth; i++) {
            UUID id = ranked.get(i);
            for (int a = 0; a < anchors.size(); a++) {
                if (anchors.get(a).contains(id)) {
                    if (reciprocalRank == 0) {
                        reciprocalRank = 1.0 / (i + 1);
                    }
                    if (credited.add(a)) {
                        dcg += gain(i);
                    }
                }
            }
        }
        double ideal = 0;
        for (int i = 0; i < Math.min(anchors.size(), RANK_K); i++) {
            ideal += gain(i);
        }
        return new Scores(recall, found > 0 ? 1 : 0, reciprocalRank, dcg / ideal);
    }

    /**
     * ANN recall@k (ADR 0030): share of the exact top k that the index also returned in its top k. 1 when the exact
     * search returns nothing.
     */
    public static double overlap(List<UUID> ann, List<UUID> exact, int k) {
        List<UUID> exactTop = exact.subList(0, Math.min(k, exact.size()));
        if (exactTop.isEmpty()) {
            return 1;
        }
        Set<UUID> annTop = new HashSet<>(ann.subList(0, Math.min(k, ann.size())));
        return (double) exactTop.stream().filter(annTop::contains).count() / exactTop.size();
    }

    private static double gain(int index) {
        return 1 / (Math.log(index + 2) / Math.log(2));
    }
}
