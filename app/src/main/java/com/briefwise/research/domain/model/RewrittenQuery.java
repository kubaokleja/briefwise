package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A search before and after query rewriting (ADR 0037): {@code query} is what runs, {@code original} what the caller
 * asked, kept so an empty narrowed search can fall back to it. {@code addedTickers} were found in the text (the
 * caller gave none); {@code period} is the filing-date window of a period phrase (the caller gave no date).
 */
public record RewrittenQuery(SearchQuery original, SearchQuery query, Set<Ticker> addedTickers,
                             Optional<PeriodWindow> period) {

    public RewrittenQuery {
        Objects.requireNonNull(original, "original");
        Objects.requireNonNull(query, "query");
        addedTickers = Set.copyOf(addedTickers);
        Objects.requireNonNull(period, "period");
    }

    /** Rewriting off: the caller's query as it is. */
    public static RewrittenQuery none(SearchQuery query) {
        return new RewrittenQuery(query, query, Set.of(), Optional.empty());
    }

    public boolean changed() {
        return !addedTickers.isEmpty() || period.isPresent();
    }

    /** What the rewrite added, e.g. {@code tickers JPM; filed 2026-10-01..2026-12-14 (reported: "third quarter")}. */
    public Optional<String> describe() {
        if (!changed()) {
            return Optional.empty();
        }
        StringBuilder text = new StringBuilder();
        if (!addedTickers.isEmpty()) {
            text.append("tickers ").append(addedTickers.stream().map(Ticker::symbol).sorted()
                    .collect(Collectors.joining(",")));
        }
        period.ifPresent(p -> text.append(text.isEmpty() ? "" : "; ").append("filed ").append(p.from()).append("..")
                .append(p.until()).append(" (").append(p.kind().name().toLowerCase(Locale.ROOT))
                .append(": \"").append(p.phrase()).append("\")"));
        return Optional.of(text.toString());
    }
}
