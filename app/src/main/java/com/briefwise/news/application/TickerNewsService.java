package com.briefwise.news.application;

import com.briefwise.news.domain.model.ClassifiedNews;
import com.briefwise.news.domain.model.Relevance;
import com.briefwise.news.domain.port.NewsRepository;
import com.briefwise.news.domain.port.TickerNewsQuery;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Recent classified news for one ticker (ADR 0038). {@code LOW} items are left out, as in the portfolio selection
 * (ADR 0017): they are listicles and passing mentions, weak evidence for "why is X down?". Ordering happens here, in
 * code; the repository returns the newest candidates unordered by relevance.
 */
@Service
class TickerNewsService implements TickerNewsQuery {

    /** Candidates read before ordering and cutting; far above a month of one company's classified news. */
    static final int CANDIDATE_LIMIT = 200;

    static final Set<Relevance> RELEVANCES = Set.of(Relevance.MEDIUM, Relevance.HIGH);

    private static final Comparator<ClassifiedNews> ORDER = Comparator
            .comparing(ClassifiedNews::relevance, Comparator.reverseOrder())
            .thenComparing(ClassifiedNews::publishedAt, Comparator.reverseOrder())
            .thenComparing(ClassifiedNews::id);

    private final NewsRepository repository;
    private final Clock clock;

    TickerNewsService(NewsRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public List<ClassifiedNews> recentFor(Ticker ticker, Duration window, int limit) {
        Objects.requireNonNull(ticker, "ticker");
        Objects.requireNonNull(window, "window");
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT + ": " + limit);
        }
        if (window.isNegative() || window.isZero() || window.compareTo(MAX_WINDOW) > 0) {
            throw new IllegalArgumentException("window must be positive and at most " + MAX_WINDOW + ": " + window);
        }
        return repository.findClassified(Set.of(ticker), clock.instant().minus(window), RELEVANCES, CANDIDATE_LIMIT)
                .stream().sorted(ORDER).limit(limit).toList();
    }
}
