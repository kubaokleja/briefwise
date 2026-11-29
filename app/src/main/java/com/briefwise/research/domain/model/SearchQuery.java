package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

/**
 * A filing search (ADR 0030): the question text, metadata filters applied inside the nearest-neighbour scan (empty
 * set = no filter on that column) and how many hits to return. {@code topK} is capped at {@value #MAX_TOP_K}: the
 * HNSW candidate list ({@code ef_search} 100) must stay well above it, and the answer step uses 5 passages.
 */
public record SearchQuery(String text, Set<Ticker> tickers, Set<FilingType> forms, Optional<LocalDate> filedFrom,
                          int topK) {

    public static final int MAX_TOP_K = 20;
    public static final int MAX_TEXT_LENGTH = 1_000;

    public SearchQuery {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("search text must not be blank");
        }
        text = text.strip();
        if (text.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("search text must be at most " + MAX_TEXT_LENGTH + " characters");
        }
        if (topK < 1 || topK > MAX_TOP_K) {
            throw new IllegalArgumentException("topK must be between 1 and " + MAX_TOP_K + ": " + topK);
        }
        tickers = Set.copyOf(tickers);
        forms = Set.copyOf(forms);
        filedFrom = filedFrom == null ? Optional.empty() : filedFrom;
    }

    /** No filters. */
    public static SearchQuery of(String text, int topK) {
        return new SearchQuery(text, Set.of(), Set.of(), Optional.empty(), topK);
    }

    public SearchQuery withTickers(Set<Ticker> newTickers) {
        return new SearchQuery(text, newTickers, forms, filedFrom, topK);
    }
}
