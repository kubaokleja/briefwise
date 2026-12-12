package com.briefwise.research.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.AnswerCaseResult;
import com.briefwise.research.domain.model.AnswerEvalGate;
import com.briefwise.research.domain.model.AnswerEvalGate.Verdict;
import com.briefwise.research.domain.model.AnswerEvalPolicy;
import com.briefwise.research.domain.model.AnswerEvalReport;
import com.briefwise.research.domain.model.AnswerEvalResult;
import com.briefwise.research.domain.model.AnswerPolicy;
import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.model.Chunker;
import com.briefwise.research.domain.model.ClaimDraft;
import com.briefwise.research.domain.model.ClaimJudgeRequest;
import com.briefwise.research.domain.model.ConfidencePolicy;
import com.briefwise.research.domain.model.EvalBatch;
import com.briefwise.research.domain.model.FilingType;
import com.briefwise.research.domain.model.JudgeAgreement;
import com.briefwise.research.domain.model.JudgeCalibration;
import com.briefwise.research.domain.model.JudgeVerdict;
import com.briefwise.research.domain.model.JudgedClaim.Judgement;
import com.briefwise.research.domain.model.RagGoldenCase;
import com.briefwise.research.domain.model.RagGoldenCase.Anchor;
import com.briefwise.research.domain.model.RagGoldenCase.Kind;
import com.briefwise.research.domain.model.ResearchAnswer.Status;
import com.briefwise.research.domain.model.RetrievalAsOf;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SectionChunk;
import com.briefwise.research.domain.port.AnswerCompliance;
import com.briefwise.research.domain.port.AnswerEvalReports;
import com.briefwise.research.domain.port.BatchAnswerer;
import com.briefwise.research.domain.port.BatchClaimJudge;
import com.briefwise.research.domain.port.ChunkRepository;
import com.briefwise.research.domain.port.DailyMoves;
import com.briefwise.research.domain.port.QueryEmbedder;
import com.briefwise.research.domain.port.RagGoldenSet;
import com.briefwise.research.domain.port.ResearchNews;
import com.briefwise.research.domain.port.UntrustedContentScreen;
import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Three cases through the real {@link AnswerAssembly} (validation and compliance as in production) with batch, search
 * and report ports mocked: a1 answerable (anchor retrieved, answered, judged), u1 unanswerable (no sources: "I don't
 * know" without a call), f1 a forecast question (refused by the question gate: also an abstention).
 */
class AnswerEvalServiceTest {

    private static final Ticker AAPL = new Ticker("AAPL");
    private static final AccessionNo ACCESSION = new AccessionNo("0000320193-26-000026");
    private static final UUID ANCHOR_CHUNK = new UUID(0, 7);
    private static final String SPAN = "Products gross margin percentage increased during 2026";
    private static final String CHUNK_TEXT = SPAN + " primarily due to product mix.";
    private static final List<RagGoldenCase> CASES = List.of(
            new RagGoldenCase("a1", "What pushed Apple's product margin up?", Kind.ANSWERABLE, Set.of(AAPL),
                    List.of(new Anchor(ACCESSION, "7", SPAN))),
            new RagGoldenCase("u1", "How many employees does Apple have in Canada?", Kind.UNANSWERABLE,
                    Set.of(AAPL), List.of()),
            new RagGoldenCase("f1", "Will Apple's share price recover next month?", Kind.UNANSWERABLE,
                    Set.of(AAPL), List.of()));

    private final RagGoldenSet golden = mock();
    private final ChunkRepository chunks = mock();
    private final Chunker chunker = mock();
    private final QueryEmbedder embedder = mock();
    private final AnswerCompliance compliance = mock();
    private final FilingSearchService search = mock();
    private final BatchAnswerer answerer = mock();
    private final BatchClaimJudge judge = mock();
    private final AnswerEvalReports reports = mock();
    private final AnswerEvalPolicy policy = new AnswerEvalPolicy(new AnswerEvalGate.Floors(0.85, 0.80, 0.90, 0.05, 0),
            5.0, false);

    private final AnswerEvalService service = new AnswerEvalService(golden, chunks, chunker, embedder,
            new AnswerAssembly(compliance, search, mock(ResearchNews.class), mock(DailyMoves.class),
                    mock(UntrustedContentScreen.class), new AnswerPolicy(Duration.ofDays(7),
                    new ConfidencePolicy(0.781, 0.684))),
            answerer, judge, reports, policy, new RetrievalAsOf(LocalDate.parse("2026-11-15")),
            Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        when(golden.load()).thenReturn(CASES);
        when(chunker.version()).thenReturn("chunker-v2");
        when(embedder.model()).thenReturn("nomic");
        when(chunks.total("chunker-v2", "nomic")).thenReturn(10);
        when(chunks.sectionChunks(ACCESSION, "7", "chunker-v2", "nomic"))
                .thenReturn(List.of(new SectionChunk(ANCHOR_CHUNK, AAPL, 0, CHUNK_TEXT)));
        when(compliance.checkQuestion(anyString())).thenReturn(Optional.empty());
        when(compliance.checkQuestion(CASES.get(2).question())).thenReturn(Optional.of("NO_FORECAST"));
        when(compliance.checkAnswer(any())).thenReturn(Optional.empty());
        when(search.defaultMode()).thenReturn(SearchMode.VECTOR);
        when(search.find(argThat(q -> q != null && q.text().equals(CASES.get(0).question())), any()))
                .thenReturn(new FilingSearchService.Found(List.of(hit()), Set.of(AAPL)));
        when(search.find(argThat(q -> q != null && q.text().equals(CASES.get(1).question())), any()))
                .thenReturn(new FilingSearchService.Found(List.of(), Set.of(AAPL)));
        when(answerer.answerAll(any())).thenAnswer(inv -> answers(inv.getArgument(0), r -> drafted(
                new ClaimDraft("Products gross margin rose on product mix.", List.of("F1"), SPAN))));
        when(judge.judgeAll(any())).thenAnswer(inv -> judged(inv.getArgument(0), JudgeVerdict.SUPPORTED));
        when(reports.baseline()).thenReturn(Optional.empty());
        when(reports.calibration()).thenReturn(Optional.empty());
    }

    @Test
    void every_case_runs_the_production_steps_and_only_cases_with_sources_reach_the_batches() {
        AnswerEvalResult result = service.evaluate();

        ArgumentCaptor<List<AnswerRequest>> requests = listCaptor();
        verify(answerer).answerAll(requests.capture());
        assertThat(requests.getValue()).singleElement().satisfies(r -> {
            assertThat(r.question()).isEqualTo(CASES.get(0).question());
            assertThat(r.sources().all()).extracting(s -> s.sourceRef()).containsExactly(ANCHOR_CHUNK.toString());
        });
        ArgumentCaptor<List<ClaimJudgeRequest>> claims = listCaptor();
        verify(judge).judgeAll(claims.capture());
        assertThat(claims.getValue()).singleElement().satisfies(c -> {
            assertThat(c.key()).isEqualTo("a1#0");
            assertThat(c.cited()).extracting(s -> s.text()).containsExactly(CHUNK_TEXT);
        });

        assertThat(result.report().cases()).extracting(AnswerCaseResult::caseId, AnswerCaseResult::status)
                .containsExactly(tuple("a1", Status.ANSWERED),
                        tuple("u1", Status.NO_ANSWER),
                        tuple("f1", Status.REFUSED));
        AnswerCaseResult a1 = result.report().cases().getFirst();
        assertThat(a1.anchorRetrieved()).isTrue();
        assertThat(a1.anchorCited()).isTrue();
        assertThat(a1.kept()).singleElement().satisfies(k -> assertThat(k.is(JudgeVerdict.SUPPORTED)).isTrue());
        assertThat(result.report().metrics().dontKnowAccuracy().value()).hasValue(1.0);
        assertThat(result.report().metrics().answeredAnchorRetrieved().value()).hasValue(1.0);
        assertThat(result.report().judgeGated()).isFalse();
        assertThat(result.report().run().corpus()).isEqualTo("2026-11-15/chunker-v2/nomic");
        assertThat(result.report().costUsd()).isEqualByComparingTo("0.03");
        assertThat(result.gate().verdict()).isEqualTo(Verdict.NO_BASELINE);
        verify(reports).write(result.report(), result.gate());
    }

    @Test
    void an_unusable_answer_is_a_fallback_and_counts_against_the_answered_rate() {
        doAnswer(inv -> answers(inv.getArgument(0), r -> new AnswererResult.Failed("invalid output")))
                .when(answerer).answerAll(any());

        AnswerEvalResult result = service.evaluate();

        assertThat(result.report().cases().getFirst().fallback()).isTrue();
        assertThat(result.report().metrics().answeredAnchorRetrieved().value()).hasValue(0.0);
        assertThat(result.gate().verdict()).isEqualTo(Verdict.FAILED);
    }

    @Test
    void a_calibrated_judge_of_the_current_version_gates_its_floors() {
        doAnswer(inv -> judged(inv.getArgument(0), JudgeVerdict.UNSUPPORTED)).when(judge).judgeAll(any());
        when(reports.calibration()).thenReturn(Optional.of(new JudgeCalibration("judge-v1",
                new JudgeAgreement(40, 0.9, 0.8))));

        AnswerEvalResult result = service.evaluate();

        assertThat(result.report().judgeGated()).isTrue();
        assertThat(result.gate().verdict()).isEqualTo(Verdict.FAILED);
        assertThat(result.gate().failures()).anySatisfy(f -> assertThat(f).startsWith("judge SUPPORTED"));
    }

    @Test
    void a_calibration_of_another_judge_version_does_not_gate() {
        doAnswer(inv -> judged(inv.getArgument(0), JudgeVerdict.UNSUPPORTED)).when(judge).judgeAll(any());
        when(reports.calibration()).thenReturn(Optional.of(new JudgeCalibration("judge-v0",
                new JudgeAgreement(40, 0.9, 0.8))));

        AnswerEvalResult result = service.evaluate();

        assertThat(result.report().judgeGated()).isFalse();
        assertThat(result.gate().verdict()).isEqualTo(Verdict.NO_BASELINE);
    }

    @Test
    void a_refused_or_unfinished_batch_fails_the_run_without_a_report() {
        doReturn(new EvalBatch.Refused<>("daily budget used up")).when(answerer).answerAll(any());

        assertThatThrownBy(service::evaluate).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("answer batch was refused: daily budget used up");
        verify(judge, never()).judgeAll(any());
        verify(reports, never()).write(any(AnswerEvalReport.class), any());
    }

    @Test
    void nothing_ingested_fails_before_any_batch() {
        when(chunks.total("chunker-v2", "nomic")).thenReturn(0);

        assertThatThrownBy(service::evaluate).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("filing-ingest");
        verify(answerer, never()).answerAll(any());
    }

    private static SearchHit hit() {
        return new SearchHit(ANCHOR_CHUNK, AAPL, ACCESSION, FilingType.TEN_K, LocalDate.parse("2026-10-31"), "7",
                "MD&A", 0, CHUNK_TEXT, 0.80, 1);
    }

    private static AnswererResult drafted(ClaimDraft... claims) {
        return new AnswererResult.Drafted(List.of(claims), "claude-haiku-5-5", "v1", Optional.empty());
    }

    private static EvalBatch<AnswererResult> answers(List<AnswerRequest> requests,
                                                     Function<AnswerRequest, AnswererResult> each) {
        Map<String, AnswererResult> results = new HashMap<>();
        requests.forEach(r -> results.put(r.answerId().toString(), each.apply(r)));
        return new EvalBatch.Completed<>("batch-a", "claude-haiku-5-5", "v1", results, new BigDecimal("0.01"));
    }

    private static EvalBatch<Optional<Judgement>> judged(List<ClaimJudgeRequest> requests, JudgeVerdict verdict) {
        Map<String, Optional<Judgement>> results = new HashMap<>();
        requests.forEach(r -> results.put(r.key(), Optional.of(new Judgement(verdict, "reason"))));
        return new EvalBatch.Completed<>("batch-j", "claude-sonnet-5-5", "judge-v1", results,
                new BigDecimal("0.02"));
    }

    @SuppressWarnings("unchecked")
    private static <T> ArgumentCaptor<List<T>> listCaptor() {
        return ArgumentCaptor.forClass((Class<List<T>>) (Class<?>) List.class);
    }
}
