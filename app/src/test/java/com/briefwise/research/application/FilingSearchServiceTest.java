package com.briefwise.research.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.FilingType;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchPolicy;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.model.VectorScan;
import com.briefwise.research.domain.port.ChunkSearch;
import com.briefwise.research.domain.port.QueryEmbedder;
import com.briefwise.shared.domain.exception.ReplayMissException;
import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FilingSearchServiceTest {

    private static final Embedding VECTOR = new Embedding(new float[] {0.6f, 0.8f});
    private static final String MODEL = "nomic-embed-text:v1.5";
    private static final SearchQuery QUERY = SearchQuery.of("Why is JPM down?", 2);

    private final QueryEmbedder embedder = mock();
    private final ChunkSearch chunks = mock();
    private final FilingSearchService service = new FilingSearchService(embedder,
            new ChunkRetriever(chunks, new SearchPolicy(SearchMode.HYBRID, 50, 60)));

    @BeforeEach
    void setUp() {
        when(embedder.embed("Why is JPM down?")).thenReturn(VECTOR);
        when(embedder.model()).thenReturn(MODEL);
    }

    @Test
    void vector_mode_searches_the_index_among_chunks_of_the_same_model_with_the_query_top_k() {
        List<SearchHit> hits = List.of(hit(1, 1));
        when(chunks.nearest(QUERY, VECTOR, MODEL, VectorScan.ANN, 2)).thenReturn(hits);

        assertThat(service.search(QUERY, SearchMode.VECTOR)).isSameAs(hits);
        verify(chunks).nearest(QUERY, VECTOR, MODEL, VectorScan.ANN, 2);
        verifyNoMoreInteractions(chunks);
    }

    @Test
    void keyword_mode_uses_only_the_full_text_side() {
        List<SearchHit> hits = List.of(hit(1, 1));
        when(chunks.keyword(QUERY, VECTOR, MODEL, 2)).thenReturn(hits);

        assertThat(service.search(QUERY, SearchMode.KEYWORD)).isSameAs(hits);
        verify(chunks).keyword(QUERY, VECTOR, MODEL, 2);
        verifyNoMoreInteractions(chunks);
    }

    @Test
    void hybrid_mode_takes_the_candidates_of_both_sides_and_fuses_them_down_to_top_k() {
        when(chunks.nearest(QUERY, VECTOR, MODEL, VectorScan.ANN, 50)).thenReturn(List.of(hit(1, 1), hit(2, 2)));
        when(chunks.keyword(QUERY, VECTOR, MODEL, 50)).thenReturn(List.of(hit(3, 1), hit(2, 2)));

        assertThat(service.search(QUERY, SearchMode.HYBRID)).extracting(h -> h.chunkId().getLeastSignificantBits())
                .containsExactly(2L, 1L);   // chunk 2 is on both lists
        assertThat(service.defaultMode()).isEqualTo(SearchMode.HYBRID);
    }

    @Test
    void a_replay_miss_stops_before_the_database() {
        when(embedder.embed(any())).thenThrow(new ReplayMissException("research-query", "abc"));

        assertThatThrownBy(() -> service.search(SearchQuery.of("unrecorded", 5), SearchMode.HYBRID))
                .isInstanceOf(ReplayMissException.class);
        verifyNoInteractions(chunks);
    }

    private static SearchHit hit(long id, int rank) {
        return new SearchHit(new UUID(0, id), new Ticker("JPM"), new AccessionNo("0000019617-26-000010"),
                FilingType.TEN_K, LocalDate.parse("2026-02-14"), "7", "MD&A", 0, "text", 0.7, rank);
    }
}
