package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.briefwise.research.domain.model.RetrievalMetrics.Scores;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Hand-computed values (ADR 0035 definitions). */
class RetrievalMetricsTest {

    private static final List<UUID> R = IntStream.range(0, 10).mapToObj(i -> new UUID(0, i)).toList();
    private static final UUID ELSEWHERE = new UUID(1, 1);

    @Test
    void one_of_two_anchors_at_rank_three() {
        Scores s = RetrievalMetrics.score(R, List.of(Set.of(R.get(2)), Set.of(ELSEWHERE)));

        assertThat(s.recallAt5()).isEqualTo(0.5);
        assertThat(s.hitAt5()).isEqualTo(1);
        assertThat(s.reciprocalRank()).isCloseTo(1.0 / 3, within(1e-12));
        // DCG 1/log2(4) = 0.5; ideal 1 + 1/log2(3) = 1.6309...
        assertThat(s.ndcgAt10()).isCloseTo(0.5 / (1 + 1 / (Math.log(3) / Math.log(2))), within(1e-12));
    }

    @Test
    void two_chunks_of_the_same_anchor_count_once() {
        Scores s = RetrievalMetrics.score(R, List.of(Set.of(R.get(0), R.get(1))));

        assertThat(s.recallAt5()).isEqualTo(1);
        assertThat(s.reciprocalRank()).isEqualTo(1);
        assertThat(s.ndcgAt10()).isCloseTo(1, within(1e-12));
    }

    @Test
    void an_anchor_at_rank_seven_counts_for_mrr_and_ndcg_but_not_recall_at_5() {
        Scores s = RetrievalMetrics.score(R, List.of(Set.of(R.get(6))));

        assertThat(s.recallAt5()).isZero();
        assertThat(s.hitAt5()).isZero();
        assertThat(s.reciprocalRank()).isCloseTo(1.0 / 7, within(1e-12));
        assertThat(s.ndcgAt10()).isCloseTo(1.0 / 3, within(1e-12));   // 1 / log2(8)
    }

    @Test
    void nothing_found_and_short_result_lists() {
        Scores s = RetrievalMetrics.score(R.subList(0, 2), List.of(Set.of(ELSEWHERE)));

        assertThat(s).isEqualTo(new Scores(0, 0, 0, 0));
        assertThatThrownBy(() -> RetrievalMetrics.score(R, List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ann_recall_is_the_share_of_the_exact_top_k_the_index_found() {
        List<UUID> exact = List.of(R.get(0), R.get(1), R.get(2), R.get(3), R.get(4));
        List<UUID> ann = List.of(R.get(0), R.get(1), R.get(2), R.get(3), R.get(5));

        assertThat(RetrievalMetrics.overlap(ann, exact, 5)).isEqualTo(0.8);
        assertThat(RetrievalMetrics.overlap(exact, exact, 5)).isEqualTo(1);
        assertThat(RetrievalMetrics.overlap(List.of(), List.of(), 5)).isEqualTo(1);
    }
}
