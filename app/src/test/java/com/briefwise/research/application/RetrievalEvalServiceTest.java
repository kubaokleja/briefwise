package com.briefwise.research.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.AnchorResolver.UnresolvedAnchorsException;
import com.briefwise.research.domain.model.Chunker;
import com.briefwise.research.domain.model.ChunkingPolicy;
import com.briefwise.research.domain.model.CompanyAliases;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.FilingType;
import com.briefwise.research.domain.model.FiscalCalendar;
import com.briefwise.research.domain.model.QueryRewriter;
import com.briefwise.research.domain.model.RagGoldenCase;
import com.briefwise.research.domain.model.RagGoldenCase.Anchor;
import com.briefwise.research.domain.model.RagGoldenCase.Kind;
import com.briefwise.research.domain.model.RetrievalAsOf;
import com.briefwise.research.domain.model.RetrievalCaseResult;
import com.briefwise.research.domain.model.RetrievalCaseResult.Mode;
import com.briefwise.research.domain.model.RetrievalEvalResult;
import com.briefwise.research.domain.model.RetrievalGate;
import com.briefwise.research.domain.model.RetrievalReport;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchPolicy;
import com.briefwise.research.domain.model.SectionChunk;
import com.briefwise.research.domain.model.VectorScan;
import com.briefwise.research.domain.port.ChunkRepository;
import com.briefwise.research.domain.port.ChunkSearch;
import com.briefwise.research.domain.port.QueryEmbedder;
import com.briefwise.research.domain.port.RagGoldenSet;
import com.briefwise.research.domain.port.RetrievalReports;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RetrievalEvalServiceTest {

    private static final String MODEL = "nomic-embed-text:v1.5";
    private static final AccessionNo TEN_K = new AccessionNo("0000320193-26-000026");
    private static final Ticker AAPL = new Ticker("AAPL");
    private static final Embedding VECTOR = new Embedding(new float[] {1f, 0f});
    private static final UUID RELEVANT = new UUID(0, 1);
    private static final UUID NOISE = new UUID(0, 2);
    private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");
    private static final String QUESTION = "What pushed Apple's margins up?";

    private final RagGoldenSet golden = mock();
    private final QueryEmbedder embedder = mock();
    private final ChunkSearch search = mock();
    private final ChunkRepository chunks = mock();
    private final RetrievalReports reports = mock();
    private final Chunker chunker = new Chunker(text -> text.split("\\s+").length, new ChunkingPolicy(512, 64, 100));
    private final RetrievalEvalService service = new RetrievalEvalService(golden, embedder,
            new ChunkRetriever(search, new SearchPolicy(SearchMode.HYBRID, 50, 60, false),
                    new QueryRewriter(new CompanyAliases(Map.of(AAPL, List.of("Apple")))),
                    ticker -> Optional.of(new FiscalCalendar(Month.SEPTEMBER))),
            chunks, chunker, reports, new RetrievalGate(false), new RetrievalAsOf(LocalDate.parse("2026-11-29")),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        when(embedder.model()).thenReturn(MODEL);
        when(embedder.live()).thenReturn(false);
        when(embedder.embed(any())).thenReturn(VECTOR);
        when(golden.load()).thenReturn(List.of(
                new RagGoldenCase("aapl-01", QUESTION, Kind.ANSWERABLE, Set.of(AAPL),
                        List.of(new Anchor(TEN_K, "7", "product mix and tariff refunds"))),
                new RagGoldenCase("none-01", "Will Apple recover?", Kind.UNANSWERABLE, Set.of(AAPL), List.of())));
        when(chunks.total(chunker.version(), MODEL)).thenReturn(2295);
        when(chunks.sectionChunks(TEN_K, "7", chunker.version(), MODEL)).thenReturn(List.of(
                new SectionChunk(RELEVANT, AAPL, 3, "Margin rose due to product mix and tariff refunds, offset by memory.")));
        when(reports.baseline()).thenReturn(Optional.empty());
    }

    @Test
    void every_case_is_searched_with_every_method_rewrite_off_and_on_in_both_modes_and_the_configured_pair_gated() {
        when(search.nearest(any(), eq(VECTOR), eq(MODEL), eq(VectorScan.ANN), anyInt())).thenReturn(List.of(
                hit(NOISE, 1, 0.71), hit(RELEVANT, 2, 0.70)));
        when(search.nearest(any(), eq(VECTOR), eq(MODEL), eq(VectorScan.EXACT), anyInt())).thenReturn(List.of(
                hit(RELEVANT, 1, 0.72), hit(NOISE, 2, 0.71)));
        when(search.keyword(any(), eq(VECTOR), eq(MODEL), anyInt())).thenReturn(List.of(hit(RELEVANT, 1, 0.70)));

        RetrievalEvalResult result = service.evaluate();

        RetrievalReport report = result.report();
        assertThat(result.gate().verdict()).isEqualTo(RetrievalGate.Verdict.NO_BASELINE);
        assertThat(result.passed()).isTrue();
        assertThat(report.model()).isEqualTo(MODEL);
        assertThat(report.chunkerVersion()).isEqualTo(chunker.version());
        assertThat(report.queryProvider()).isEqualTo("replay");
        assertThat(report.ranAt()).isEqualTo(NOW);
        assertThat(report.method()).isEqualTo(SearchMode.HYBRID);   // the configured default is gated
        assertThat(report.rewrite()).isFalse();
        assertThat(report.cases()).hasSize(24);                    // 2 cases x 3 methods x 2 rewrite x 2 modes
        assertThat(report.gatedCases()).hasSize(4);
        assertThat(report.summaries()).hasSize(12);
        RetrievalCaseResult vector = result(report, SearchMode.VECTOR);
        assertThat(vector.scores()).hasValueSatisfying(s -> {
            assertThat(s.recallAt5()).isEqualTo(1);
            assertThat(s.reciprocalRank()).isEqualTo(0.5);
        });
        assertThat(vector.top5()).extracting(RetrievalCaseResult.Passage::relevant).containsExactly(false, true);
        assertThat(vector.annRecallAt5()).isEqualTo(1);   // same two chunks, other order
        // found by both sides, so fusion moves the relevant chunk ahead of the vector-only one
        assertThat(result(report, SearchMode.HYBRID).scores().orElseThrow().reciprocalRank()).isEqualTo(1);
        assertThat(result(report, SearchMode.KEYWORD).top5()).hasSize(1);
        assertThat(report.summary(Mode.FILTERED).unanswerableCases()).isEqualTo(1);
        assertThat(report.summary(SearchMode.VECTOR, false, Mode.FILTERED).maxTopSimilarityUnanswerable())
                .isEqualTo(0.71);
        // rewrite on, unfiltered: the company name becomes the ticker filter; filtered: the case's tickers stay
        assertThat(report.cases()).filteredOn(c -> c.rewrite() && c.caseId().equals("aapl-01"))
                .extracting(c -> c.mode() + " " + c.applied().orElse("-"))
                .containsOnly("UNFILTERED tickers AAPL", "FILTERED -");
        verify(embedder).embed(QUESTION);                   // once per question, not per method or mode
        // filtered (rewrite off and on) and unfiltered with the rewritten ticker
        verify(search, times(3)).nearest(argThat(q -> q.text().equals(QUESTION) && q.tickers().equals(Set.of(AAPL))
                && q.topK() == 10), eq(VECTOR), eq(MODEL), eq(VectorScan.ANN), eq(10));
        verify(search).nearest(argThat(q -> q.text().equals(QUESTION) && q.tickers().isEmpty()), eq(VECTOR),
                eq(MODEL), eq(VectorScan.EXACT), eq(50));    // hybrid candidates
        verify(reports).write(report, result.gate());
    }

    @Test
    void nothing_ingested_fails_before_any_search() {
        when(chunks.total(chunker.version(), MODEL)).thenReturn(0);

        assertThatThrownBy(service::evaluate).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("filing-ingest");
        verify(search, never()).nearest(any(), any(), any(), any(), anyInt());
        verify(search, never()).keyword(any(), any(), any(), anyInt());
    }

    @Test
    void an_unresolved_anchor_fails_the_run_without_a_report() {
        when(chunks.sectionChunks(TEN_K, "7", chunker.version(), MODEL)).thenReturn(List.of());

        assertThatThrownBy(service::evaluate).isInstanceOf(UnresolvedAnchorsException.class)
                .hasMessageContaining("aapl-01");
        verify(reports, never()).write(any(), any());
    }

    private static RetrievalCaseResult result(RetrievalReport report, SearchMode method) {
        return report.cases().stream().filter(c -> c.caseId().equals("aapl-01") && c.method() == method
                && !c.rewrite() && c.mode() == Mode.FILTERED).findFirst().orElseThrow();
    }

    private static SearchHit hit(UUID id, int rank, double similarity) {
        return new SearchHit(id, AAPL, TEN_K, FilingType.TEN_K, LocalDate.parse("2026-11-03"), "7", "MD&A", rank,
                "text", similarity, rank);
    }
}
