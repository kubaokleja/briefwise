package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Deterministic query rewriting (ADR 0037): fills the filters a question implies but the caller left empty. Tickers
 * come from {@link CompanyAliases} when the caller gave none; a filing-date window comes from {@link PeriodResolver}
 * when the caller gave no date. The question text itself is never changed, so the query embedding stays the same.
 * Fiscal phrases use the common calendar of the query's tickers (calendar quarters with no ticker).
 */
public final class QueryRewriter {

    private final CompanyAliases aliases;

    public QueryRewriter(CompanyAliases aliases) {
        this.aliases = Objects.requireNonNull(aliases, "aliases");
    }

    /**
     * @param calendars the fiscal calendar of a ticker, empty if unknown (no annual report stored)
     */
    public RewrittenQuery rewrite(SearchQuery query, LocalDate asOf,
                                  Function<Ticker, Optional<FiscalCalendar>> calendars) {
        Set<Ticker> added = query.tickers().isEmpty() ? aliases.mentioned(query.text()) : Set.of();
        SearchQuery rewritten = added.isEmpty() ? query : query.withTickers(added);
        Optional<PeriodWindow> period = query.hasDateFilter() ? Optional.empty()
                : PeriodResolver.resolve(query.text(), asOf, commonCalendar(rewritten.tickers(), calendars));
        if (period.isPresent()) {
            rewritten = rewritten.withFiled(period.get().from(), period.get().until());
        }
        return new RewrittenQuery(query, rewritten, added, period);
    }

    /** Calendar quarters for no ticker; empty if a ticker's calendar is unknown or the tickers disagree. */
    static Optional<FiscalCalendar> commonCalendar(Set<Ticker> tickers,
                                                   Function<Ticker, Optional<FiscalCalendar>> calendars) {
        if (tickers.isEmpty()) {
            return Optional.of(FiscalCalendar.CALENDAR);
        }
        Set<Optional<FiscalCalendar>> distinct = tickers.stream().map(calendars).collect(Collectors.toSet());
        return distinct.size() == 1 ? distinct.iterator().next() : Optional.empty();
    }
}
