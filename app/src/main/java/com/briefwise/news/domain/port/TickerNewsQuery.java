package com.briefwise.news.domain.port;

import com.briefwise.news.domain.model.ClassifiedNews;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Duration;
import java.util.List;

/**
 * Inbound port: the recent classified news about one company, for the research answer (ADR 0038, A2). Unlike
 * {@link RelevantNewsQuery} it needs no portfolio: the RM asks about a ticker.
 */
public interface TickerNewsQuery {

    /** Largest {@code limit} accepted. */
    int MAX_LIMIT = 10;

    /** Longest {@code window} accepted. */
    Duration MAX_WINDOW = Duration.ofDays(30);

    /**
     * {@code CLASSIFIED} items with relevance {@code MEDIUM} or {@code HIGH} that name {@code ticker} among their
     * affected tickers, published within {@code window} before now; {@code HIGH} first, then newest; at most
     * {@code limit}.
     *
     * @throws IllegalArgumentException if {@code limit} is not between 1 and {@link #MAX_LIMIT} or {@code window} is
     *                                  not positive and at most {@link #MAX_WINDOW}
     */
    List<ClassifiedNews> recentFor(Ticker ticker, Duration window, int limit);
}
