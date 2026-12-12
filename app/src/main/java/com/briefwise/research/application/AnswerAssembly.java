package com.briefwise.research.application;

import com.briefwise.research.domain.model.AnswerPolicy;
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
import com.briefwise.research.domain.model.ResearchSources;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.model.SourceContent;
import com.briefwise.research.domain.port.AnswerCompliance;
import com.briefwise.research.domain.port.DailyMoves;
import com.briefwise.research.domain.port.ResearchNews;
import com.briefwise.research.domain.port.UntrustedContentScreen;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The steps of a cited answer around the model call (ADR 0038), shared by the live answer and the answer eval
 * (ADR 0040), so the eval measures exactly what production does: the question gate, the sources, and the validation
 * plus compliance check of the drafted claims. No storage, no model call.
 */
@Component
class AnswerAssembly {

    /** The answer gets the top 5 filing passages (DESIGN 12). */
    static final int FILING_PASSAGES = ResearchSources.MAX_FILINGS;

    private static final Logger log = LoggerFactory.getLogger(AnswerAssembly.class);

    private final AnswerCompliance compliance;
    private final FilingSearchService search;
    private final ResearchNews news;
    private final DailyMoves moves;
    private final UntrustedContentScreen screen;
    private final AnswerPolicy policy;

    AnswerAssembly(AnswerCompliance compliance, FilingSearchService search, ResearchNews news, DailyMoves moves,
                   UntrustedContentScreen screen, AnswerPolicy policy) {
        this.compliance = compliance;
        this.search = search;
        this.news = news;
        this.moves = moves;
        this.screen = screen;
        this.policy = policy;
    }

    /** @throws IllegalArgumentException if the question is blank or longer than 1,000 characters */
    static SearchQuery query(String question, Optional<Ticker> ticker) {
        return new SearchQuery(question, ticker.map(Set::of).orElse(Set.of()), Set.of(), Optional.empty(),
                FILING_PASSAGES);
    }

    /** The question gate: the rule a forecast or advice question breaks, if any. */
    Optional<String> questionRefusal(String question) {
        return compliance.checkQuestion(question);
    }

    /** The search mode the sources come from (the default, gated by the retrieval eval). */
    SearchMode searchMode() {
        return search.defaultMode();
    }

    /** Pre-check of the query embedding budget. */
    void ensureSearchAvailable() {
        search.ensureAvailable();
    }

    /**
     * What the answer is built from.
     *
     * @param tickers the companies the search filtered on (the RM's, or the rewriter's), sorted
     * @param hits    the filing passages, as numbered {@code F1..} in {@code sources}
     */
    record Gathered(List<Ticker> tickers, List<SearchHit> hits, ResearchSources sources, SourceCount count) {
    }

    /**
     * The filing passages of the search (rewritten, default mode, top 5); if exactly one company is known, also its
     * recent news (screened, suspected items left out) and its daily move.
     */
    Gathered gather(SearchQuery query) {
        FilingSearchService.Found found = search.find(query, search.defaultMode());
        List<Ticker> tickers = found.tickers().stream().sorted(Comparator.comparing(Ticker::symbol)).toList();
        Optional<Ticker> company = tickers.size() == 1 ? Optional.of(tickers.getFirst()) : Optional.empty();
        Optional<SourceContent> move = company.flatMap(moves::latest);
        List<SourceContent> recentNews = company.map(this::screenedNews).orElse(List.of());
        List<SourceContent> filings = found.hits().stream().map(AnswerAssembly::filingSource).toList();
        return new Gathered(tickers, found.hits(), ResearchSources.of(move, recentNews, filings),
                new SourceCount(filings.size(), recentNews.size(), move.isPresent()));
    }

    /**
     * Drafted claims to an answer: {@link AnswerValidator} drops claims failing a check (none left is
     * {@code NO_ANSWER}); a compliance violation in the kept claims refuses the whole answer; otherwise
     * {@code ANSWERED} with a confidence derived in code. {@code steps} hears {@code VALIDATING} and, if reached,
     * {@code COMPLIANCE}.
     */
    ResearchAnswer conclude(UUID id, String question, List<Ticker> tickers, ResearchSources sources,
                            AnswererResult.Drafted drafted, Instant now, Consumer<Stage> steps) {
        Optional<Generation> generation = Optional.of(
                new Generation(drafted.model(), drafted.promptVersion(), drafted.generationId()));
        steps.accept(Stage.VALIDATING);
        AnswerValidator.Result checked = AnswerValidator.validate(drafted.claims(), sources);
        if (!checked.dropped().isEmpty()) {
            log.info("Research answer {}: {} of {} claims dropped {}", id, checked.dropped().size(), checked.total(),
                    checked.dropped().stream().map(d -> d.reason().name()).toList());
        }
        if (checked.kept().isEmpty()) {
            return noAnswer(id, question, tickers, checked.dropped(), sources, false, generation, now);
        }
        steps.accept(Stage.COMPLIANCE);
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

    static ResearchAnswer refused(UUID id, String question, List<Ticker> tickers, String rule, Instant now) {
        return new ResearchAnswer(id, question, tickers, Status.REFUSED, List.of(), List.of(), List.of(),
                Optional.empty(), Optional.of(rule), false, Optional.empty(), now);
    }

    static ResearchAnswer noAnswer(UUID id, String question, List<Ticker> tickers, List<DroppedClaim> dropped,
                                   ResearchSources sources, boolean fallback, Optional<Generation> generation,
                                   Instant now) {
        return new ResearchAnswer(id, question, tickers, Status.NO_ANSWER, List.of(), dropped, sources.all(),
                Optional.empty(), Optional.empty(), fallback, generation, now);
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
        return new SourceContent(hit.chunkId().toString(), label, hit.text(), Optional.of(hit.similarity()),
                hit.sourceUrl());
    }
}
