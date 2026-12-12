package com.briefwise.research;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.AnswerEvalMetrics;
import com.briefwise.research.domain.model.AnswerEvalReport;
import com.briefwise.research.domain.model.AnswerEvalResult;
import com.briefwise.research.domain.model.AnswerStep;
import com.briefwise.research.domain.model.FailedFiling;
import com.briefwise.research.domain.model.FilingIngestSummary;
import com.briefwise.research.domain.model.FilingType;
import com.briefwise.research.domain.model.IngestOutcome;
import com.briefwise.research.domain.model.IngestedFiling;
import com.briefwise.research.domain.model.QueryRecordingSummary;
import com.briefwise.research.domain.model.ResearchAnswer;
import com.briefwise.research.domain.model.RetrievalCaseResult.Mode;
import com.briefwise.research.domain.model.RetrievalEvalResult;
import com.briefwise.research.domain.model.RetrievalReport;
import com.briefwise.research.domain.model.RetrievalSummary;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.port.AnswerEvals;
import com.briefwise.research.domain.port.AnswerProgress;
import com.briefwise.research.domain.port.FilingIngest;
import com.briefwise.research.domain.port.FilingSearch;
import com.briefwise.research.domain.port.QueryRecording;
import com.briefwise.research.domain.port.ResearchAnswers;
import com.briefwise.research.domain.port.RetrievalEvals;
import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * The only class other contexts may import from {@code research}. Methods are added
 * with the milestone that implements them (DESIGN 6.2); no logic here, delegate only.
 */
@Component
public class ResearchFacade {

    private final FilingIngest ingest;
    private final QueryRecording queryRecording;
    private final FilingSearch search;
    private final RetrievalEvals retrievalEvals;
    private final ResearchAnswers answers;
    private final AnswerEvals answerEvals;

    ResearchFacade(FilingIngest ingest, QueryRecording queryRecording, FilingSearch search,
                   RetrievalEvals retrievalEvals, ResearchAnswers answers, AnswerEvals answerEvals) {
        this.ingest = ingest;
        this.queryRecording = queryRecording;
        this.search = search;
        this.retrievalEvals = retrievalEvals;
        this.answers = answers;
        this.answerEvals = answerEvals;
    }

    /**
     * Answers an RM's research question ("why is AAPL down?") from cited sources only (DESIGN 7.3, ADR 0038), and
     * stores the answer for audit and reload. A forecast or advice question is refused before any LLM call; up to 5
     * filing passages, plus the company's recent news and daily move when one company is known (the {@code ticker},
     * or the one the query rewriter finds); claims are validated in code (citation, quote, numbers) and checked
     * against the compliance rules. Internal to the RM: no client disclaimer.
     *
     * @throws IllegalArgumentException if the question is blank or longer than 1,000 characters
     * @throws com.briefwise.shared.domain.exception.UsageLimitExceededException if a daily budget (query embedding,
     *         answer) is used up; nothing is stored
     * @throws com.briefwise.shared.domain.exception.ReplayMissException in replay mode (demo, CI), for an input never
     *         recorded
     * @throws com.briefwise.shared.domain.exception.FeatureUnavailableException if no chat model is configured
     */
    public ResearchAnswerView ask(AskRequest request) {
        return view(answers.ask(request.question(), request.ticker()));
    }

    /**
     * As {@link #ask(AskRequest)}, reporting progress to {@code progress} on the calling thread (ADR 0039): the answer
     * id first, then the steps, never model text. The answer is stored even if the listener's client went away.
     */
    public ResearchAnswerView ask(AskRequest request, AskProgress progress) {
        return view(answers.ask(request.question(), request.ticker(), new AnswerProgress() {
            @Override
            public void started(UUID answerId) {
                progress.started(answerId);
            }

            @Override
            public void step(AnswerStep step) {
                progress.step(view(step));
            }
        }));
    }

    /**
     * The checks a streamed answer runs before it starts (ADR 0039): the question, then, unless the question is one
     * the compliance gate refuses without a model, the query embedding and answer budgets and the chat model.
     *
     * @throws IllegalArgumentException if the question is blank or longer than 1,000 characters
     * @throws com.briefwise.shared.domain.exception.UsageLimitExceededException if a daily budget is used up
     * @throws com.briefwise.shared.domain.exception.FeatureUnavailableException if no chat model is configured
     */
    public void checkCanAsk(AskRequest request) {
        answers.checkCanAsk(request.question());
    }

    /**
     * A stored research answer, as it was given.
     *
     * @throws com.briefwise.shared.domain.exception.ResourceNotFoundException if no answer has this id
     */
    public ResearchAnswerView getAnswer(UUID id) {
        return view(answers.get(id));
    }

    /**
     * The end-to-end answer eval (ADR 0040): every golden question answered in one Message Batch with the production
     * prompt (first attempt), validated and compliance-checked as in production, every kept claim judged by a
     * stronger model in a second batch; reported in {@code evals/results/research-answer/} and gated on the floors and
     * the baseline. Paid: run only on demand or when the research prompts or the golden set change.
     *
     * @throws IllegalStateException if nothing is ingested, an anchor matches no chunk, or a batch was refused (budget,
     *                               no Anthropic model) or did not complete
     */
    public AnswerEvalView evaluateAnswers() {
        AnswerEvalResult result = answerEvals.evaluate();
        AnswerEvalReport report = result.report();
        AnswerEvalMetrics m = report.metrics();
        String message = result.gate().failures().isEmpty() ? result.gate().message()
                : result.gate().message() + "; " + String.join("; ", result.gate().failures());
        return new AnswerEvalView(result.gate().verdict().name(), result.passed(), message,
                report.run().answerModel(), report.run().judgeModel(), report.judgeGated(), m.cases(),
                m.dontKnowAccuracy().value(), m.answeredAnchorRetrieved().value(), m.supported().value(),
                m.unsupported().value(), report.costUsd());
    }

    /**
     * The retrieval eval (ADR 0034, 0035): every golden question searched in both modes, scored against its anchors,
     * reported in {@code evals/results/research-retrieval/} and gated on filtered recall@5 against the committed
     * baseline. No LLM; with the {@code eval} profile no embedding model either.
     *
     * @throws IllegalStateException if no chunks are stored, an anchor matches no chunk or the golden set is invalid
     * @throws com.briefwise.shared.domain.exception.ReplayMissException if a golden question was never recorded
     */
    public RetrievalEvalView evaluateRetrieval() {
        RetrievalEvalResult result = retrievalEvals.evaluate();
        RetrievalReport report = result.report();
        RetrievalSummary filtered = report.summary(Mode.FILTERED);
        RetrievalSummary unfiltered = report.summary(Mode.UNFILTERED);
        return new RetrievalEvalView(result.gate().verdict().name(), result.passed(), result.gate().message(),
                report.model(), report.chunkerVersion(), report.queryProvider(), report.method().name(),
                report.golden().cases(), filtered.recallAt5(), unfiltered.recallAt5(), filtered.mrrAt10(),
                filtered.ndcgAt10(), filtered.annRecallAt5(), report.misses(Mode.FILTERED).size());
    }

    /**
     * Filing search (ADR 0030, 0036): the query is embedded with the configured query embedder, then the chunks of
     * the same model are ranked by cosine similarity ({@code vector}), by full-text match of the query's words
     * ({@code keyword}) or by both fused by reciprocal rank ({@code hybrid}); no mode = the configured default.
     * Filters (ticker, form, filing date) apply in every mode. Sections flagged by the injection screen were never
     * chunked, so they never appear.
     *
     * @throws IllegalArgumentException if the query is blank or too long, {@code topK} is outside 1..20, a form is
     *         not {@code 10-K}, {@code 10-Q} or {@code 8-K}, or the mode is unknown
     * @throws com.briefwise.shared.domain.exception.ReplayMissException in replay mode (demo, eval), for a query that
     *         was never recorded
     * @throws com.briefwise.shared.domain.exception.UsageLimitExceededException if the query budget is used up
     */
    public List<SearchHitView> searchFilings(FilingSearchRequest request) {
        Set<FilingType> forms = request.forms().stream()
                .map(f -> FilingType.fromForm(f).orElseThrow(() -> new IllegalArgumentException("Unknown form: " + f)))
                .collect(Collectors.toSet());
        SearchQuery query = new SearchQuery(request.query(), request.tickers(), forms, request.filedFrom(),
                request.topK());
        SearchMode mode = request.mode().map(ResearchFacade::searchMode).orElseGet(search::defaultMode);
        return search.search(query, mode).stream()
                .map(h -> new SearchHitView(h.chunkId(), h.ticker(), h.accessionNo().value(), h.form().form(),
                        h.filedAt(), h.itemId(), h.sectionTitle(), h.ordinal(), h.text(), h.similarity(), h.rank()))
                .toList();
    }

    /**
     * Fetches one filing of a company, screens its sections (ADR 0013), stores it, and chunks and embeds its clean
     * sections (ADR 0027 to 0030). Safe to repeat: the same content hash leaves the stored filing as it is (its
     * chunks are rebuilt only if missing or stale), a different one replaces its sections and chunks.
     *
     * @param accessionNo dashed ({@code 0000320193-26-000026}) or the 18 digits
     * @throws IllegalArgumentException if the accession number is malformed or the instrument has no filings on
     *         EDGAR (a fund)
     * @throws com.briefwise.shared.domain.exception.ResourceNotFoundException if the ticker is unknown or the source
     *         does not list the filing for the company
     * @throws com.briefwise.research.domain.model.FilingSourceUnavailableException if the source fails after retries
     * @throws IllegalStateException if the source is misconfigured, a snapshot file was edited, the vector snapshot
     *         has no vector for a chunk, or the embedding model returns another dimension
     */
    public IngestedFilingView ingestFiling(Ticker ticker, String accessionNo) {
        return view(ingest.ingestFiling(ticker, new AccessionNo(accessionNo)));
    }

    /**
     * Ingests the filings the corpus policy picks for one company (ADR 0025): the latest 10-K, the 10-Qs since, the
     * relevant 8-Ks of the lookback. A failing filing is reported and the others are ingested.
     *
     * @throws com.briefwise.shared.domain.exception.ResourceNotFoundException if the ticker is unknown
     * @throws IllegalStateException if the source is misconfigured or a snapshot file was edited
     */
    public FilingIngestSummaryView ingestFilings(Ticker ticker) {
        return view(ingest.ingestFilings(ticker));
    }

    /**
     * {@link #ingestFilings} for every company held in a portfolio; funds are reported as skipped.
     *
     * @throws IllegalStateException if the source is misconfigured or a snapshot file was edited
     */
    public FilingIngestSummaryView ingestHeld() {
        return view(ingest.ingestHeld());
    }

    /**
     * Records the query embeddings of every golden-set question with the live model (ADR 0029): only questions
     * without a recording are embedded, so recorded vectors never move. Explicit local step
     * ({@code record-query-embeddings} job), never in a test.
     *
     * @throws IllegalStateException if the query provider is not the live model, or the golden set or the fixture
     *         file is invalid
     */
    public QueryRecordingView recordQueryEmbeddings() {
        QueryRecordingSummary s = queryRecording.recordGoldenQueries();
        return new QueryRecordingView(s.model(), s.questions(), s.embedded(), s.kept(), s.dropped());
    }

    private static SearchMode searchMode(String mode) {
        try {
            return SearchMode.valueOf(mode.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown search mode: " + mode + " (vector, keyword or hybrid)", e);
        }
    }

    private static StepView view(AnswerStep step) {
        return new StepView(step.stage().name(), step.elapsed().toMillis(),
                step.sources().map(c -> new SourceCountView(c.filings(), c.news(), c.move())));
    }

    private static ResearchAnswerView view(ResearchAnswer a) {
        return new ResearchAnswerView(a.id(), a.question(), a.tickers(), a.status().name(), a.text(),
                a.aiGenerated(), a.claims().stream().map(c -> new ClaimView(c.text(), c.sourceIds(), c.quote())).toList(),
                a.sources().stream().map(s -> new AnswerSourceView(s.id(), s.type().name(), s.sourceRef(), s.label(),
                        s.text(), s.similarity(), s.url())).toList(),
                a.confidence().map(Enum::name), a.refusalRule(), a.fallback(),
                a.dropped().stream().map(d -> new DroppedClaimView(d.claim().text(), d.claim().sourceIds(),
                        d.claim().quote(), d.reason().name(), d.detail())).toList(),
                a.generation().map(ResearchAnswer.Generation::model),
                a.generation().map(ResearchAnswer.Generation::promptVersion), a.createdAt());
    }

    private static IngestedFilingView view(IngestedFiling f) {
        return new IngestedFilingView(f.ticker(), f.ref().accessionNo().value(), f.ref().type().form(),
                f.ref().filedAt(), IngestOutcomeView.valueOf(f.outcome().name()), f.sections(), f.suspectedSections(),
                f.chunking().chunks(), f.chunking().rebuilt());
    }

    private static FilingIngestSummaryView view(FilingIngestSummary s) {
        return new FilingIngestSummaryView(s.companies(), s.skipped(), s.selected(),
                (int) s.count(IngestOutcome.INSERTED), (int) s.count(IngestOutcome.REPLACED),
                (int) s.count(IngestOutcome.UNCHANGED), s.sections(), s.suspectedSections(), s.chunks(),
                s.rechunkedFilings(), s.embeddedTokens(), s.embeddingBatches(), s.embeddingLatency(),
                s.ingested().stream().map(ResearchFacade::view).toList(),
                s.failed().stream().map(ResearchFacade::view).toList());
    }

    private static FailedFilingView view(FailedFiling f) {
        return new FailedFilingView(f.ticker(), f.accessionNo().map(AccessionNo::value), f.reason());
    }

    public enum IngestOutcomeView { INSERTED, REPLACED, UNCHANGED }

    /** A research question; {@code ticker}: the company asked about, if the RM names one. */
    public record AskRequest(String question, Optional<Ticker> ticker) {}

    /**
     * A research answer. {@code status}: {@code ANSWERED}, {@code NO_ANSWER} ("I don't know"; {@code fallback} when
     * the model output stayed unusable) or {@code REFUSED} ({@code refusalRule}, e.g. {@code NO_FORECAST}).
     * {@code text}: what the RM sees, the kept claims with their source ids or the fixed reply; {@code aiGenerated}
     * when it came from the model. {@code confidence} ({@code LOW}, {@code MEDIUM}, {@code HIGH}) only when answered,
     * derived in code. {@code sources}: everything the model was given (third-party text: render as text only);
     * {@code dropped}: claims the validator removed, for audit. {@code model} / {@code promptVersion}: empty when no
     * LLM was called.
     */
    public record ResearchAnswerView(UUID id, String question, List<Ticker> tickers, String status, String text,
                                     boolean aiGenerated, List<ClaimView> claims, List<AnswerSourceView> sources,
                                     Optional<String> confidence, Optional<String> refusalRule, boolean fallback,
                                     List<DroppedClaimView> dropped, Optional<String> model,
                                     Optional<String> promptVersion, Instant createdAt) {}

    /**
     * Progress of one research answer (ADR 0039), called on the thread that builds it. Must not throw: a failed
     * delivery does not stop the answer.
     */
    public interface AskProgress {

        /** First call: the id the answer will be stored under (reload it with {@link #getAnswer}). */
        void started(UUID answerId);

        void step(StepView step);
    }

    /**
     * {@code step}: {@code RETRIEVING}, {@code SOURCES_FOUND} (with {@code sources}), {@code ANSWERING},
     * {@code VALIDATING}, {@code COMPLIANCE}; a step that does not happen is skipped. {@code elapsedMs}: since the
     * start of the answer.
     */
    public record StepView(String step, long elapsedMs, Optional<SourceCountView> sources) {}

    /** Filing passages, news items and whether the daily move is a source. */
    public record SourceCountView(int filings, int news, boolean move) {}

    /** A kept claim: its text, the ids of the sources it cites and the verbatim quote that supports it. */
    public record ClaimView(String text, List<String> sourceIds, String quote) {}

    /**
     * A source of the answer: {@code id} as cited ({@code M1}, {@code N1..}, {@code F1..}), {@code type}
     * ({@code MARKET_DATA}, {@code NEWS}, {@code FILING}), {@code sourceRef} (news id, chunk id, {@code TICKER:date}),
     * a {@code label} for the RM, the exact {@code text} the model saw, for filings the retrieval similarity, and a
     * {@code url} (EDGAR document or news article; empty for the move and older answers).
     */
    public record AnswerSourceView(String id, String type, String sourceRef, String label, String text,
                                   Optional<Double> similarity, Optional<String> url) {}

    /** {@code reason}: {@code UNKNOWN_SOURCE}, {@code QUOTE_NOT_FOUND}, {@code UNGROUNDED_NUMBER}, ... */
    public record DroppedClaimView(String text, List<String> sourceIds, String quote, String reason, String detail) {}

    /**
     * An answer eval run (ADR 0040): the gate {@code verdict} ({@code NO_BASELINE}, {@code PASSED}, {@code FAILED},
     * {@code REGRESSED}, {@code NOT_COMPARABLE}, {@code BASELINE_ACCEPTED}), whether it {@code passed}, the models,
     * whether the judge floors gated ({@code judgeGated}: a calibrated judge), the headline rates (empty when nothing
     * was measured) and the cost of both batches.
     */
    public record AnswerEvalView(String verdict, boolean passed, String message, String answerModel, String judgeModel,
                                 boolean judgeGated, int cases, OptionalDouble dontKnowAccuracy,
                                 OptionalDouble answeredAnchorRetrieved, OptionalDouble supported,
                                 OptionalDouble unsupported, BigDecimal costUsd) {}

    /**
     * A retrieval eval run: the gate {@code verdict} ({@code NO_BASELINE}, {@code PASSED}, {@code REGRESSED},
     * {@code NOT_COMPARABLE}, {@code BASELINE_ACCEPTED}), whether it {@code passed}, what was measured and the headline
     * metrics of the gated search {@code method} ({@code VECTOR}, {@code KEYWORD}, {@code HYBRID});
     * {@code filteredMisses} is the number of answerable cases with an anchor missing from the filtered top 5.
     */
    public record RetrievalEvalView(String verdict, boolean passed, String message, String model,
                                    String chunkerVersion, String queryProvider, String method, int cases,
                                    double filteredRecallAt5, double unfilteredRecallAt5, double filteredMrrAt10,
                                    double filteredNdcgAt10, double filteredAnnRecallAt5, int filteredMisses) {}

    /**
     * A filing search: {@code query} text, optional filters (empty set = any ticker / form; {@code forms} as
     * {@code 10-K}, {@code 10-Q}, {@code 8-K}), how many hits ({@code topK}, 1 to 20) and the {@code mode}
     * ({@code vector}, {@code keyword}, {@code hybrid}; empty = the configured default).
     */
    public record FilingSearchRequest(String query, Set<Ticker> tickers, Set<String> forms,
                                      Optional<LocalDate> filedFrom, int topK, Optional<String> mode) {}

    /**
     * One hit: the chunk, where it comes from (ticker, accession, form, filing date, section item and title, position
     * in the section), its text, cosine {@code similarity} to the query (in every mode) and {@code rank} in the
     * requested mode (1 = best).
     */
    public record SearchHitView(UUID chunkId, Ticker ticker, String accessionNo, String form, LocalDate filedAt,
                                String itemId, String sectionTitle, int ordinal, String text, double similarity,
                                int rank) {}

    /** {@code embedded}: new questions sent to the model; {@code kept}: already recorded; {@code dropped}: obsolete. */
    public record QueryRecordingView(String model, int questions, int embedded, int kept, int dropped) {}

    /**
     * {@code suspectedSections}: flagged by the injection screen, stored but never chunked or retrieved;
     * {@code chunks}: the filing's chunks now; {@code rechunked}: rebuilt and embedded in this call.
     */
    public record IngestedFilingView(Ticker ticker, String accessionNo, String form, LocalDate filedAt,
                                     IngestOutcomeView outcome, int sections, int suspectedSections, int chunks,
                                     boolean rechunked) {}

    /** {@code accessionNo} is empty when the company's listing itself failed. */
    public record FailedFilingView(Ticker ticker, Optional<String> accessionNo, String reason) {}

    /**
     * {@code companies}: asked for; {@code skipped}: without EDGAR filings; {@code selected}: picked by the corpus
     * policy; then the outcome counts, the chunk and embedding metrics of ADR 0028 (model tokens, model calls and
     * the time in them; zero when vectors came from the snapshot) and every ingested and failed filing.
     */
    public record FilingIngestSummaryView(List<Ticker> companies, List<Ticker> skipped, int selected, int inserted,
                                          int replaced, int unchanged, int sections, int suspectedSections,
                                          int chunks, int rechunkedFilings, int embeddedTokens, int embeddingBatches,
                                          Duration embeddingLatency, List<IngestedFilingView> filings,
                                          List<FailedFilingView> failed) {}
}
