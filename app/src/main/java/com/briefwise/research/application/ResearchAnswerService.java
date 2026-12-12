package com.briefwise.research.application;

import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswerStep;
import com.briefwise.research.domain.model.AnswerStep.SourceCount;
import com.briefwise.research.domain.model.AnswerStep.Stage;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.model.ResearchAnswer;
import com.briefwise.research.domain.model.ResearchAnswerNotFoundException;
import com.briefwise.research.domain.model.ResearchSources;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.port.AnswerProgress;
import com.briefwise.research.domain.port.ResearchAnswerRepository;
import com.briefwise.research.domain.port.ResearchAnswerer;
import com.briefwise.research.domain.port.ResearchAnswers;
import com.briefwise.shared.domain.exception.FeatureUnavailableException;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The cited research answer (DESIGN 7.3, ADR 0038). In order, each step able to end it without an LLM call:
 * <ol>
 *   <li>question gate: a forecast or advice question is refused ({@code REFUSED});</li>
 *   <li>sources ({@link AnswerAssembly#gather}): filing passages, plus news and the daily move when one company is
 *       known; no sources at all means "I don't know" ({@code NO_ANSWER});</li>
 *   <li>the answer model; output still invalid after the re-ask, or a provider error, is a flagged fallback
 *       {@code NO_ANSWER};</li>
 *   <li>validation and the compliance check ({@link AnswerAssembly#conclude}).</li>
 * </ol>
 * Every outcome is stored for audit and reload. A used-up budget, a replay miss or no chat model stores nothing.
 * Progress goes to an {@link AnswerProgress} listener and the log, with the time since the start (ADR 0039).
 */
@Service
class ResearchAnswerService implements ResearchAnswers {

    static final String FEATURE = "research-answer";

    private static final Logger log = LoggerFactory.getLogger(ResearchAnswerService.class);

    private final AnswerAssembly assembly;
    private final ResearchAnswerer answerer;
    private final ResearchAnswerRepository repository;
    private final Clock clock;

    ResearchAnswerService(AnswerAssembly assembly, ResearchAnswerer answerer, ResearchAnswerRepository repository,
                          Clock clock) {
        this.assembly = assembly;
        this.answerer = answerer;
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public void checkCanAsk(String question) {
        SearchQuery query = AnswerAssembly.query(question, Optional.empty());
        if (assembly.questionRefusal(query.text()).isPresent()) {
            return;   // refused without any model call, so no budget is needed
        }
        assembly.ensureSearchAvailable();
        answerer.ensureAvailable();
    }

    @Override
    public ResearchAnswer ask(String question, Optional<Ticker> ticker, AnswerProgress progress) {
        SearchQuery query = AnswerAssembly.query(question, ticker);
        UUID id = UUID.randomUUID();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);   // as stored, so a reload is equal
        Steps steps = new Steps(id, progress);
        progress.started(id);
        Optional<String> refusal = assembly.questionRefusal(query.text());
        if (refusal.isPresent()) {
            log.info("Research question {} refused before any LLM call: {}", id, refusal.get());
            return stored(AnswerAssembly.refused(id, query.text(), ticker.stream().toList(), refusal.get(), now));
        }

        steps.report(Stage.RETRIEVING);
        AnswerAssembly.Gathered gathered = assembly.gather(query);
        steps.sourcesFound(gathered.count());
        ResearchSources sources = gathered.sources();
        if (sources.isEmpty()) {
            log.info("Research question {}: no sources, so no LLM call", id);
            return stored(AnswerAssembly.noAnswer(id, query.text(), gathered.tickers(), List.of(), sources, false,
                    Optional.empty(), now));
        }

        steps.report(Stage.ANSWERING);
        AnswererResult result = answerer.answer(new AnswerRequest(id, query.text(), sources));
        return switch (result) {
            case AnswererResult.Deferred(String reason) -> throw new FeatureUnavailableException(FEATURE, reason);
            case AnswererResult.Failed(String reason) -> {
                log.warn("Research answer {} fell back to \"I don't know\": {}", id, reason);
                yield stored(AnswerAssembly.noAnswer(id, query.text(), gathered.tickers(), List.of(), sources, true,
                        Optional.empty(), now));
            }
            case AnswererResult.Drafted drafted -> stored(assembly.conclude(id, query.text(), gathered.tickers(),
                    sources, drafted, now, steps::report));
        };
    }

    @Override
    public ResearchAnswer get(UUID id) {
        return repository.findById(id).orElseThrow(() -> new ResearchAnswerNotFoundException(id));
    }

    private ResearchAnswer stored(ResearchAnswer answer) {
        repository.save(answer);
        log.info("Research answer {}: {}{}", answer.id(), answer.status(),
                answer.confidence().map(c -> " (" + c + ")").orElse(""));
        return answer;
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
}
