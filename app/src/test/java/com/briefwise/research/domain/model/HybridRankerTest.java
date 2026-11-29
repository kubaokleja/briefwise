package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HybridRankerTest {

    private static final int K = 60;

    @Test
    void a_chunk_on_both_lists_beats_chunks_on_one_list_at_similar_ranks() {
        // a: vector 1           -> 1/61            = 0.01639
        // b: vector 2, keyword 3 -> 1/62 + 1/63    = 0.03200
        // c: keyword 1           -> 1/61            = 0.01639 (ties a: better single rank equal, then id)
        // d: keyword 2           -> 1/62            = 0.01613
        List<SearchHit> vector = List.of(hit(0xa, 1, 0.80), hit(0xb, 2, 0.79));
        List<SearchHit> keyword = List.of(hit(0xc, 1, 0.60), hit(0xd, 2, 0.55), hit(0xb, 3, 0.79));

        List<SearchHit> fused = HybridRanker.fuse(vector, keyword, K, 10);

        assertThat(fused).extracting(h -> h.chunkId().getLeastSignificantBits()).containsExactly(0xbL, 0xaL, 0xcL,
                0xdL);
        assertThat(fused).extracting(SearchHit::rank).containsExactly(1, 2, 3, 4);
        assertThat(fused.getFirst().similarity()).isEqualTo(0.79);   // fields kept, only the rank changes
    }

    @Test
    void equal_scores_go_to_the_better_single_rank_then_to_chunk_id_as_text() {
        // x: vector 1 + keyword 3 = 1/61 + 1/63; y: vector 3 + keyword 1 = the same; best rank 1 both -> id order
        UUID high = UUID.fromString("ffffffff-0000-0000-0000-000000000000");   // negative msb: first for compareTo
        UUID low = UUID.fromString("0fffffff-0000-0000-0000-000000000000");
        List<SearchHit> vector = List.of(hit(high, 1), hit(id(0x1), 2), hit(low, 3));
        List<SearchHit> keyword = List.of(hit(low, 1), hit(id(0x2), 2), hit(high, 3));

        List<SearchHit> fused = HybridRanker.fuse(vector, keyword, K, 2);

        assertThat(fused).extracting(SearchHit::chunkId).containsExactly(low, high);   // Postgres' unsigned order
    }

    @Test
    void top_k_cuts_and_one_empty_side_returns_the_other_in_its_order() {
        List<SearchHit> vector = List.of(hit(0x1, 1, 0.9), hit(0x2, 2, 0.8), hit(0x3, 3, 0.7));

        assertThat(HybridRanker.fuse(vector, List.of(), K, 2)).extracting(SearchHit::chunkId)
                .containsExactly(id(0x1), id(0x2));
        assertThat(HybridRanker.fuse(List.of(), List.of(), K, 5)).isEmpty();
    }

    @Test
    void k_and_top_k_must_be_positive() {
        assertThatThrownBy(() -> HybridRanker.fuse(List.of(), List.of(), 0, 5))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HybridRanker.fuse(List.of(), List.of(), K, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void the_policy_needs_candidates_for_the_largest_top_k() {
        assertThat(new SearchPolicy(SearchMode.HYBRID, 50, 60).candidates()).isEqualTo(50);
        assertThatThrownBy(() -> new SearchPolicy(SearchMode.HYBRID, 19, 60))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("20");
        assertThatThrownBy(() -> new SearchPolicy(SearchMode.HYBRID, 50, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SearchPolicy(null, 50, 60)).isInstanceOf(IllegalArgumentException.class);
    }

    private static UUID id(long n) {
        return new UUID(0, n);
    }

    private static SearchHit hit(long n, int rank, double similarity) {
        return hit(id(n), rank, similarity);
    }

    private static SearchHit hit(UUID id, int rank) {
        return hit(id, rank, 0.5);
    }

    private static SearchHit hit(UUID id, int rank, double similarity) {
        return new SearchHit(id, new Ticker("AAPL"), new AccessionNo("0000320193-26-000026"), FilingType.TEN_K,
                LocalDate.parse("2026-11-03"), "7", "MD&A", rank, "text", similarity, rank);
    }
}
