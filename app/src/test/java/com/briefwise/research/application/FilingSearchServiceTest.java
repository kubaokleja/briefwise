package com.briefwise.research.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.CompanyAliases;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.FiscalCalendar;
import com.briefwise.research.domain.model.FilingType;
import com.briefwise.research.domain.model.QueryRewriter;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchPolicy;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.model.VectorScan;
import com.briefwise.research.domain.port.ChunkSearch;
import com.briefwise.research.domain.port.QueryEmbedder;
import com.briefwise.shared.domain.exception.ReplayMissException;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FilingSearchServiceTest {

    private static final Embedding VECTOR = new Embedding(new float[] {0.6f, 0.8f});
    private static final String MODEL = "nomic-embed-text:v1.5";
    private static final SearchQuery QUERY = SearchQuery.of("Why is JPM down?", 2);
    private static final Instant TODAY = Instant.parse("2026-11-29T08:00:00Z");

    private final QueryEmbedder embedder = mock();
    private final ChunkSearch chunks = mock();
    private final FilingSearchService service = service(false);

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

    @Test
    void with_rewriting_on_the_question_names_the_company_and_the_quarter_as_of_today() {
        SearchQuery question = SearchQuery.of("How much did JPMorgan set aside in the third quarter?", 2);
        SearchQuery narrowed = question.withTickers(Set.of(new Ticker("JPM")))
                .withFiled(LocalDate.parse("2026-10-01"), LocalDate.parse("2026-11-29"));   // capped at today
        when(embedder.embed(question.text())).thenReturn(VECTOR);
        List<SearchHit> hits = List.of(hit(1, 1));
        when(chunks.nearest(narrowed, VECTOR, MODEL, VectorScan.ANN, 2)).thenReturn(hits);

        assertThat(service(true).search(question, SearchMode.VECTOR)).isSameAs(hits);
        verify(embedder).embed(question.text());   // the text is never changed, so one embedding
        verify(chunks).nearest(narrowed, VECTOR, MODEL, VectorScan.ANN, 2);
        verifyNoMoreInteractions(chunks);
    }

    @Test
    void find_reports_the_company_the_rewriter_found_even_after_a_fallback() {
        SearchQuery question = SearchQuery.of("How did JPMorgan do last quarter?", 2);
        when(embedder.embed(question.text())).thenReturn(VECTOR);
        when(chunks.nearest(any(), eq(VECTOR), eq(MODEL), eq(VectorScan.ANN), eq(2))).thenReturn(List.of());

        FilingSearchService.Found found = service(true).find(question, SearchMode.VECTOR);

        assertThat(found.hits()).isEmpty();
        assertThat(found.tickers()).containsExactly(new Ticker("JPM"));   // news and the move still have a company
        assertThat(service.find(question, SearchMode.VECTOR).tickers()).isEmpty();   // rewriting off
    }

    @Test
    void a_narrowed_query_without_hits_falls_back_to_the_callers_query() {
        SearchQuery question = SearchQuery.of("How did JPMorgan do last quarter?", 2);
        when(embedder.embed(question.text())).thenReturn(VECTOR);
        List<SearchHit> hits = List.of(hit(1, 1));
        when(chunks.nearest(any(), eq(VECTOR), eq(MODEL), eq(VectorScan.ANN), eq(2))).thenReturn(List.of());
        when(chunks.nearest(question, VECTOR, MODEL, VectorScan.ANN, 2)).thenReturn(hits);

        assertThat(service(true).search(question, SearchMode.VECTOR)).isSameAs(hits);
        verify(chunks).nearest(argThat(q -> !q.equals(question) && q.hasDateFilter()), eq(VECTOR), eq(MODEL),
                eq(VectorScan.ANN), eq(2));
        verify(chunks).nearest(question, VECTOR, MODEL, VectorScan.ANN, 2);
    }

    @Test
    void with_rewriting_off_the_callers_query_runs_unchanged() {
        SearchQuery question = SearchQuery.of("How did JPMorgan do last quarter?", 2);
        when(embedder.embed(question.text())).thenReturn(VECTOR);
        when(chunks.nearest(question, VECTOR, MODEL, VectorScan.ANN, 2)).thenReturn(List.of());

        assertThat(service.search(question, SearchMode.VECTOR)).isEmpty();
        verify(chunks).nearest(question, VECTOR, MODEL, VectorScan.ANN, 2);
        verifyNoMoreInteractions(chunks);
    }

    private FilingSearchService service(boolean rewrite) {
        QueryRewriter rewriter = new QueryRewriter(new CompanyAliases(Map.of(new Ticker("JPM"), List.of("JPMorgan"))));
        return new FilingSearchService(embedder, new ChunkRetriever(chunks,
                new SearchPolicy(SearchMode.HYBRID, 50, 60, rewrite), rewriter,
                ticker -> Optional.of(FiscalCalendar.CALENDAR)), Clock.fixed(TODAY, ZoneOffset.UTC));
    }

    private static SearchHit hit(long id, int rank) {
        return new SearchHit(new UUID(0, id), new Ticker("JPM"), new AccessionNo("0000019617-26-000010"),
                FilingType.TEN_K, LocalDate.parse("2026-02-14"), "7", "MD&A", 0, "text", 0.7, rank);
    }
}
