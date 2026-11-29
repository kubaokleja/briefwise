package com.briefwise.research.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.port.ChunkSearch;
import com.briefwise.research.domain.port.QueryEmbedder;
import com.briefwise.shared.domain.exception.ReplayMissException;
import java.util.List;
import org.junit.jupiter.api.Test;

class FilingSearchServiceTest {

    private static final Embedding VECTOR = new Embedding(new float[] {0.6f, 0.8f});

    private final QueryEmbedder embedder = mock();
    private final ChunkSearch chunks = mock();
    private final FilingSearchService service = new FilingSearchService(embedder, chunks);

    @Test
    void the_query_is_embedded_and_searched_among_chunks_of_the_same_model() {
        SearchQuery query = SearchQuery.of("Why is JPM down?", 5);
        List<SearchHit> hits = List.of();
        when(embedder.embed("Why is JPM down?")).thenReturn(VECTOR);
        when(embedder.model()).thenReturn("nomic-embed-text:v1.5");
        when(chunks.search(query, VECTOR, "nomic-embed-text:v1.5", SearchMode.EXACT)).thenReturn(hits);

        assertThat(service.search(query, SearchMode.EXACT)).isSameAs(hits);
        verify(chunks).search(query, VECTOR, "nomic-embed-text:v1.5", SearchMode.EXACT);
    }

    @Test
    void a_replay_miss_stops_before_the_database() {
        when(embedder.embed(any())).thenThrow(new ReplayMissException("research-query", "abc"));

        assertThatThrownBy(() -> service.search(SearchQuery.of("unrecorded", 5), SearchMode.ANN))
                .isInstanceOf(ReplayMissException.class);
        verifyNoInteractions(chunks);
    }
}
