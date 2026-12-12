package com.briefwise.research.application;

import com.briefwise.research.domain.model.AnswerPolicy;
import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswerStep;
import com.briefwise.research.domain.model.AnswerStep.SourceCount;
import com.briefwise.research.domain.model.AnswerStep.Stage;
import com.briefwise.research.domain.model.AnswerValidator;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.model.Confidence;
import com.briefwise.research.domain.model.DroppedClaim;
import com.briefwise.research.domain.model.NewsPassage;
import com.briefwise.research.domain.model.ResearchAnswer;
import com.briefwise.research.domain.model.ResearchAnswer.Generation;
import com.briefwise.research.domain.model.ResearchAnswer.Status;
import com.briefwise.research.domain.model.ResearchAnswerNotFoundException;
import com.briefwise.research.domain.model.ResearchSources;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.model.SourceContent;
import com.briefwise.research.domain.port.AnswerCompliance;
import com.briefwise.research.domain.port.AnswerProgress;
import com.briefwise.research.domain.port.DailyMoves;
import com.briefwise.research.domain.port.ResearchAnswerRepository;
import com.briefwise.research.domain.port.ResearchAnswerer;
import com.briefwise.research.domain.port.ResearchAnswers;
import com.briefwise.research.domain.port.ResearchNews;
import com.briefwise.research.domain.port.UntrustedContentScreen;
import com.briefwise.shared.domain.exception.FeatureUnavailableException;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The cited research answer (DESIGN 7.3, ADR 0038). In order, each step able to end it without an LLM call:
 * <ol>
 *   <li>question gate: a forecast or advice question is refused ({@code REFUSED});</li>
 *   <li>sources: filing passages from the slice 6 search (rewritten, default mode, top 5); if exactly one company is
 *       known (the RM's ticker, or the one the rewriter found), its recent news (screened, suspected items left out)
 *       and its daily move; no sources at all means "I don't know" ({@code NO_ANSWER});</li>
 *   <li>the answer model; output still invalid after the re-ask, or a provider error, is a flagged fallback
 *       {@code NO_ANSWER};</li>
 *   <li>{@link AnswerValidator}: claims failing a check are dropped; none left is {@code NO_ANSWER};</li>
 *   <li>the compliance check on the kept claims: a violation refuses the whole answer ({@code REFUSED});</li>
 *   <li>otherwise {@code ANSWERED}, with a confidence derived in code.</li>
 * </ol>
 * Every outcome is stored for audit and reload. A used-up budget, a replay miss or no chat model stores nothing.
 * Progress goes to an {@link AnswerProgress} listener and the log, with the time since the start (ADR 0039).
 */
@Service
class ResearchAnswerService implements ResearchAnswers {

    /** The answer gets the top 5 filing passages (DESIGN 12). */
    static final int FILING_PASSAGES = ResearchSources.MAX_FILINGS;

    static final String FEATURE = "research-answer";

    private static final Logger log = LoggerFactory.getLogger(ResearchAnswerService.class);

    private final AnswerCompliance compliance;
    private final FilingSearchService search;
    private final ResearchNews news;
    private final DailyMoves moves;
    private final UntrustedContentScreen screen;
    private final ResearchAnswerer answerer;
    private final ResearchAnswerRepository repository;
    private final AnswerPolicy policy;
    private final Clock clock;

    ResearchAnswerService(AnswerCompliance compliance, FilingSearchService search, ResearchNews news,
                          DailyMoves moves, UntrustedContentScreen screen, ResearchAnswerer answerer,
                          ResearchAnswerRepository repository, AnswerPolicy policy, Clock clock) {
        this.compliance = compliance;
        this.search = search;
        this.news = news;
        this.moves = moves;
        this.screen = screen;
        this.answerer = answerer;
        this.repository = repository;
        this.policy = policy;
        this.clock = clock;
    }

    @Override
    public void checkCanAsk(String question) {
        SearchQuery query = query(question, Optional.empty());
        if (compliance.checkQuestion(query.text()).isPresent()) {
            return;   // refused without any model call, so no budget is needed
        }
        search.ensureAvailable();
        answerer.ensureAvailable();
    }

    @Override
    public ResearchAnswer ask(String question, Optional<Ticker> ticker, AnswerProgress progress) {
        SearchQuery query = query(question, ticker);
        UUID id = UUID.randomUUID();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);   // as stored, so a reload is equal
        Steps steps = new Steps(id, progress);
        progress.started(id);
        Optional<String> refusal = compliance.checkQuestion(query.text());
        if (refusal.isPresent()) {
            log.info("Research question {} refused before any LLM call: {}", id, refusal.get());
            return stored(new ResearchAnswer(id, query.text(), ticker.stream().toList(), Status.REFUSED, List.of(),
                    List.of(), List.of(), Optional.empty(), refusal, false, Optional.empty(), now));
        }

        steps.report(Stage.RETRIEVING);
        FilingSearchService.Found found = search.find(query, search.defaultMode());
        List<Ticker> tickers = found.tickers().stream().sorted(Comparator.comparing(Ticker::symbol)).toList();
        Optional<Ticker> company = tickers.size() == 1 ? Optional.of(tickers.getFirst()) : Optional.empty();
        Optional<SourceContent> move = company.flatMap(moves::latest);
        List<SourceContent> recentNews = company.map(this::screenedNews).orElse(List.of());
        List<SourceContent> filings = found.hits().stream().map(ResearchAnswerService::filingSource).toList();
        steps.sourcesFound(new SourceCount(filings.size(), recentNews.size(), move.isPresent()));
        ResearchSources sources = ResearchSources.of(move, recentNews, filings);
        if (sources.isEmpty()) {
            log.info("Research question {}: no sources, so no LLM call", id);
            return stored(noAnswer(id, query.text(), tickers, List.of(), sources, false, Optional.empty(), now));
        }

        steps.report(Stage.ANSWERING);
        AnswererResult result = answerer.answer(new AnswerRequest(id, query.text(), sources));
        return switch (result) {
            case AnswererResult.Deferred(String reason) -> throw new FeatureUnavailableException(FEATURE, reason);
            case AnswererResult.Failed(String reason) -> {
                log.warn("Research answer {} fell back to \"I don't know\": {}", id, reason);
                yield stored(noAnswer(id, query.text(), tickers, List.of(), sources, true, Optional.empty(), now));
            }
            case AnswererResult.Drafted drafted ->
                    stored(validated(id, query.text(), tickers, sources, drafted, steps, now));
        };
    }

    @Override
    public ResearchAnswer get(UUID id) {
        return repository.findById(id).orElseThrow(() -> new ResearchAnswerNotFoundException(id));
    }

    private ResearchAnswer validated(UUID id, String question, List<Ticker> tickers, ResearchSources sources,
                                     AnswererResult.Drafted drafted, Steps steps, Instant now) {
        Optional<Generation> generation = Optional.of(
                new Generation(drafted.model(), drafted.promptVersion(), drafted.generationId()));
        steps.report(Stage.VALIDATING);
        AnswerValidator.Result checked = AnswerValidator.validate(drafted.claims(), sources);
        if (!checked.dropped().isEmpty()) {
            log.info("Research answer {}: {} of {} claims dropped {}", id, checked.dropped().size(), checked.total(),
                    checked.dropped().stream().map(d -> d.reason().name()).toList());
        }
        if (checked.kept().isEmpty()) {
            return noAnswer(id, question, tickers, checked.dropped(), sources, false, generation, now);
        }
        steps.report(Stage.COMPLIANCE);
        Optional<String> violation = compliance.checkAnswer(checked.kept());
        if (violation.isPresent()) {
            log.warn("Research answer {} refused: the claims break {}", id, violation.get());
            return new ResearchAnswer(id, question, tickers, Status.REFUSED, List.of(), checked.dropped(),
                    sources.all(), Optional.empty(), violation, false, generation, now);
        }
        Confidence confidence = policy.confidence().assess(checked.kept().size(), checked.total(),
                sources.topSimilarity());
        return new ResearchAnswer(id, question, tickers, Status.ANSWERED, checked.kept(), checked.dropped(),
                sources.all(), Optional.of(confidence), Optional.empty(), false, generation, now);
    }

    private static ResearchAnswer noAnswer(UUID id, String question, List<Ticker> tickers,
                                           List<DroppedClaim> dropped, ResearchSources sources, boolean fallback,
                                           Optional<Generation> generation, Instant now) {
        return new ResearchAnswer(id, question, tickers, Status.NO_ANSWER, List.of(), dropped, sources.all(),
                Optional.empty(), Optional.empty(), fallback, generation, now);
    }

    private ResearchAnswer stored(ResearchAnswer answer) {
        repository.save(answer);
        log.info("Research answer {}: {}{}", answer.id(), answer.status(),
                answer.confidence().map(c -> " (" + c + ")").orElse(""));
        return answer;
    }

    private static SearchQuery query(String question, Optional<Ticker> ticker) {
        return new SearchQuery(question, ticker.map(Set::of).orElse(Set.of()), Set.of(), Optional.empty(),
                FILING_PASSAGES);
    }

    /** Reports steps to the listener and logs each with the time since the start (latency target: DESIGN 12). */
    private static final class Steps {

        private final UUID id;
        private final AnswerProgress progress;
        private final long start = System.nanoTime();

        Steps(UUID id, AnswerProgress progress) {
            this.id = id;
            this.progress = progress;
        }

        void report(Stage stage) {
            emit(AnswerStep.of(stage, elapsed()));
        }

        void sourcesFound(SourceCount count) {
            emit(AnswerStep.sourcesFound(count, elapsed()));
        }

        private Duration elapsed() {
            return Duration.ofNanos(System.nanoTime() - start);
        }

        private void emit(AnswerStep step) {
            log.info("Research answer {}: {} at {} ms{}", id, step.stage(), step.elapsed().toMillis(),
                    step.sources().map(c -> " " + c).orElse(""));
            progress.step(step);
        }
    }

    /** News is untrusted text: a suspected item is left out, never sent to the model. */
    private List<SourceContent> screenedNews(Ticker ticker) {
        List<SourceContent> kept = new ArrayList<>();
        for (NewsPassage item : news.recentFor(ticker, policy.newsWindow(), ResearchSources.MAX_NEWS)) {
            if (screen.screenNews(item.id(), item.text()).suspected()) {
                log.warn("News item {} left out of the research sources: injection suspected", item.id());
            } else {
                kept.add(item.toSource());
            }
        }
        return kept;
    }

    /** Filing chunks were screened at ingest (ADR 0013): a flagged section was never chunked. */
    private static SourceContent filingSource(SearchHit hit) {
        String label = hit.ticker().symbol() + " " + hit.form().form() + " " + hit.filedAt() + ", " + hit.itemId()
                + " " + hit.sectionTitle();
        return new SourceContent(hit.chunkId().toString(), label, hit.text(), Optional.of(hit.similarity()));
    }
}
