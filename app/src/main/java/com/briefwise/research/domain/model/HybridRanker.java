package com.briefwise.research.domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reciprocal rank fusion (RRF, ADR 0036): a chunk's score is the sum of {@code 1 / (k + rank)} over the lists it
 * appears in. Only ranks count, so a cosine similarity and a full-text rank (different scales) never need
 * normalising; a chunk found by both sides beats one found by a single side at a similar rank. A larger {@code k}
 * flattens the difference between first and tenth place (k = 60: 1/61 vs 1/70).
 * <p>
 * Equal scores: the better single rank first, then chunk id as text (Postgres' unsigned uuid order; Java's
 * {@link UUID#compareTo} is signed and disagrees), so the result is deterministic.
 */
public final class HybridRanker {

    private HybridRanker() {
    }

    /**
     * The {@code topK} best of both lists by RRF score, ranks renumbered from 1. A hit keeps the fields of the list
     * it came from first (vector before keyword); both carry the same cosine similarity.
     */
    public static List<SearchHit> fuse(List<SearchHit> vector, List<SearchHit> keyword, int rrfK, int topK) {
        if (rrfK < 1 || topK < 1) {
            throw new IllegalArgumentException("rrfK and topK must be positive: " + rrfK + ", " + topK);
        }
        Map<UUID, Fused> fused = new LinkedHashMap<>();
        for (List<SearchHit> list : List.of(vector, keyword)) {
            for (SearchHit hit : list) {
                fused.computeIfAbsent(hit.chunkId(), id -> new Fused(hit)).add(hit.rank(), rrfK);
            }
        }
        List<Fused> ordered = new ArrayList<>(fused.values());
        ordered.sort(Comparator.comparingDouble(Fused::score).reversed()
                .thenComparingInt(Fused::bestRank)
                .thenComparing(f -> f.hit.chunkId().toString()));
        List<SearchHit> result = new ArrayList<>();
        for (Fused f : ordered.subList(0, Math.min(topK, ordered.size()))) {
            SearchHit h = f.hit;
            result.add(new SearchHit(h.chunkId(), h.ticker(), h.accessionNo(), h.form(), h.filedAt(), h.itemId(),
                    h.sectionTitle(), h.ordinal(), h.text(), h.similarity(), result.size() + 1, h.sourceUrl()));
        }
        return List.copyOf(result);
    }

    private static final class Fused {
        private final SearchHit hit;
        private double score;
        private int bestRank = Integer.MAX_VALUE;

        Fused(SearchHit hit) {
            this.hit = hit;
        }

        void add(int rank, int rrfK) {
            score += 1.0 / (rrfK + rank);
            bestRank = Math.min(bestRank, rank);
        }

        double score() {
            return score;
        }

        int bestRank() {
            return bestRank;
        }
    }
}
