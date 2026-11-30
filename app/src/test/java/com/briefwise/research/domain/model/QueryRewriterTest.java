package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class QueryRewriterTest {

    private static final LocalDate AS_OF = LocalDate.parse("2026-11-29");
    private static final Ticker AAPL = new Ticker("AAPL");
    private static final Ticker JPM = new Ticker("JPM");
    private static final Ticker NEWCO = new Ticker("NEWCO");
    private static final Map<Ticker, FiscalCalendar> KNOWN = Map.of(
            AAPL, new FiscalCalendar(Month.SEPTEMBER), JPM, FiscalCalendar.CALENDAR);
    private static final Function<Ticker, Optional<FiscalCalendar>> CALENDARS = t -> Optional.ofNullable(KNOWN.get(t));
    private static final QueryRewriter REWRITER = new QueryRewriter(new CompanyAliases(Map.of(
            AAPL, List.of("Apple"), JPM, List.of("JPMorgan"), NEWCO, List.of("Newco"))));

    @Test
    void tickers_and_a_fiscal_quarter_come_from_the_question_and_the_text_is_unchanged() {
        SearchQuery question = SearchQuery.of("What drove Apple's third quarter?", 5);

        RewrittenQuery r = REWRITER.rewrite(question, AS_OF, CALENDARS);

        assertThat(r.original()).isEqualTo(question);
        assertThat(r.query().text()).isEqualTo(question.text());
        assertThat(r.query().tickers()).containsExactly(AAPL);
        assertThat(r.query().filedFrom()).contains(LocalDate.parse("2026-07-01"));   // Apple's Q3 ends in June
        assertThat(r.query().filedUntil()).contains(LocalDate.parse("2026-09-13"));
        assertThat(r.changed()).isTrue();
        assertThat(r.describe()).contains(
                "tickers AAPL; filed 2026-07-01..2026-09-13 (reported: \"third quarter\")");
    }

    @Test
    void the_callers_filters_win() {
        SearchQuery filtered = new SearchQuery("How did Apple do in the third quarter?", Set.of(JPM), Set.of(),
                Optional.empty(), 5);
        SearchQuery dated = new SearchQuery("How did Apple do in the third quarter?", Set.of(), Set.of(),
                Optional.of(LocalDate.parse("2026-01-01")), 5);

        RewrittenQuery keepsTickers = REWRITER.rewrite(filtered, AS_OF, CALENDARS);
        RewrittenQuery keepsDates = REWRITER.rewrite(dated, AS_OF, CALENDARS);

        assertThat(keepsTickers.addedTickers()).isEmpty();
        assertThat(keepsTickers.query().tickers()).containsExactly(JPM);
        assertThat(keepsTickers.query().filedFrom()).contains(LocalDate.parse("2026-10-01"));   // JPM: calendar Q3
        assertThat(keepsDates.period()).isEmpty();
        assertThat(keepsDates.query().filedFrom()).contains(LocalDate.parse("2026-01-01"));
        assertThat(keepsDates.query().tickers()).containsExactly(AAPL);
    }

    @Test
    void companies_with_different_or_unknown_calendars_leave_fiscal_phrases_alone_but_not_months() {
        assertThat(REWRITER.rewrite(SearchQuery.of("Apple and JPMorgan in the third quarter", 5), AS_OF, CALENDARS)
                .period()).isEmpty();
        assertThat(REWRITER.rewrite(SearchQuery.of("Newco last quarter", 5), AS_OF, CALENDARS).period()).isEmpty();
        assertThat(REWRITER.rewrite(SearchQuery.of("Apple and JPMorgan bonds in November", 5), AS_OF, CALENDARS)
                .period()).hasValueSatisfying(p -> assertThat(p.from()).isEqualTo(LocalDate.parse("2026-11-01")));
    }

    @Test
    void no_company_means_calendar_quarters_and_nothing_found_means_no_change() {
        RewrittenQuery quarter = REWRITER.rewrite(SearchQuery.of("Which banks grew in the third quarter?", 5), AS_OF,
                CALENDARS);
        RewrittenQuery plain = REWRITER.rewrite(SearchQuery.of("Why are banks down?", 5), AS_OF, CALENDARS);

        assertThat(quarter.query().filedFrom()).contains(LocalDate.parse("2026-10-01"));
        assertThat(quarter.query().tickers()).isEmpty();
        assertThat(plain.changed()).isFalse();
        assertThat(plain.query()).isEqualTo(plain.original());
        assertThat(plain.describe()).isEmpty();
        assertThat(RewrittenQuery.none(plain.original()).changed()).isFalse();
    }
}
