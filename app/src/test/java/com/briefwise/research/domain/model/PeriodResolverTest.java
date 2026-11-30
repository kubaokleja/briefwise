package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.research.domain.model.PeriodWindow.Kind;
import java.time.LocalDate;
import java.time.Month;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PeriodResolverTest {

    private static final LocalDate AS_OF = LocalDate.parse("2026-11-29");
    private static final Optional<FiscalCalendar> CALENDAR = Optional.of(FiscalCalendar.CALENDAR);

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            How much did JPMorgan set aside for bad loans in the third quarter? | REPORTED | 2026-10-01 | 2026-11-29
            What worries did the CEO flag with the Q3 numbers?                  | REPORTED | 2026-10-01 | 2026-11-29
            What explains Exxon's much higher second-quarter profit?            | REPORTED | 2026-07-01 | 2026-09-13
            How much did Amazon invest in the first quarter?                    | REPORTED | 2026-04-01 | 2026-06-14
            How did trading do in 3Q?                                           | REPORTED | 2026-10-01 | 2026-11-29
            How did the fourth quarter go?                                      | REPORTED | 2026-01-01 | 2026-03-16
            How strong were Apple's sales in the December quarter?              | REPORTED | 2026-01-01 | 2026-03-16
            Why did JPMorgan buy back less stock last quarter?                  | REPORTED | 2026-10-01 | 2026-11-29
            How did margins develop in Q3 2025?                                 | REPORTED | 2025-10-01 | 2025-12-14
            Q3 and the September quarter in one view                            | REPORTED | 2026-10-01 | 2026-11-29
            Did Apple raise new debt in November?                               | EVENT    | 2026-11-01 | 2026-11-29
            Which company did Nvidia agree to buy in September?                 | EVENT    | 2026-09-01 | 2026-10-07
            What happened in mid-September?                                     | EVENT    | 2026-09-01 | 2026-10-07
            What was announced in November 2025?                                | EVENT    | 2025-11-01 | 2025-12-07
            What changed last November?                                         | EVENT    | 2025-11-01 | 2025-12-07
            Did a hacking incident disrupt production this summer?              | EVENT    | 2026-06-01 | 2026-09-07
            What drove the jump in data-centre sales last spring?               | EVENT    | 2026-03-01 | 2026-06-07
            What happened in the fall?                                          | EVENT    | 2026-09-01 | 2026-11-29
            How much will the deals dilute EPS this year?                       | EVENT    | 2026-01-01 | 2026-11-29
            What has the company announced year-to-date?                        | EVENT    | 2026-01-01 | 2026-11-29
            Any news this month?                                                | EVENT    | 2026-11-01 | 2026-11-29
            """)
    void calendar_phrases(String question, Kind kind, LocalDate from, LocalDate until) {
        assertThat(PeriodResolver.resolve(question, AS_OF, CALENDAR)).hasValueSatisfying(w -> {
            assertThat(w.kind()).isEqualTo(kind);
            assertThat(w.from()).isEqualTo(from);
            assertThat(w.until()).isEqualTo(until);
        });
    }

    @ParameterizedTest(name = "{0} ({1})")
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            What drove Apple's third quarter?            | SEPTEMBER | REPORTED | 2026-07-01 | 2026-09-13
            What did Nvidia say about its first quarter? | JANUARY   | REPORTED | 2026-05-01 | 2026-07-14
            How did Microsoft's latest quarter go?       | JUNE      | REPORTED | 2026-10-01 | 2026-11-29
            What did Apple report for fiscal 2026?       | SEPTEMBER | REPORTED | 2026-10-01 | 2026-11-29
            What did Apple say in its last fiscal year?  | SEPTEMBER | REPORTED | 2026-10-01 | 2026-11-29
            What pushed margins up this fiscal year?     | SEPTEMBER | EVENT    | 2026-10-01 | 2026-11-29
            What is P&G paying per share this quarter?   | JUNE      | EVENT    | 2026-10-01 | 2026-11-29
            What did Nvidia earn in FY2026?              | JANUARY   | REPORTED | 2026-02-01 | 2026-04-16
            """)
    void fiscal_phrases_use_the_company_calendar(String question, Month yearEnd, Kind kind, LocalDate from,
                                                 LocalDate until) {
        assertThat(PeriodResolver.resolve(question, AS_OF, Optional.of(new FiscalCalendar(yearEnd))))
                .hasValueSatisfying(w -> {
                    assertThat(w.kind()).isEqualTo(kind);
                    assertThat(w.from()).isEqualTo(from);
                    assertThat(w.until()).isEqualTo(until);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Will Nvidia's share price recover next month?",
            "Why did Tesla shares fall today?",
            "What will JPMorgan's dividend be in 2027?",
            "How are JPMorgan and P&G handling shareholder payouts lately?",
            "Compare the recent bond deals of Apple and Nvidia.",
            "How fast did Amazon's cloud unit grow at the start of the year?",
            "Nvidia may cut prices in China",
            "How did Q3 compare with Q2?",                 // two windows: no guess
            "What will the fourth quarter of 2026 bring?",  // not over yet
            "What changed in November and in September?"})
    void vague_future_or_conflicting_phrases_give_no_window(String question) {
        assertThat(PeriodResolver.resolve(question, AS_OF, CALENDAR)).isEmpty();
    }

    @Test
    void fiscal_phrases_need_a_calendar_but_calendar_named_ones_do_not() {
        assertThat(PeriodResolver.resolve("What did they report in the third quarter?", AS_OF, Optional.empty()))
                .isEmpty();
        assertThat(PeriodResolver.resolve("What did Apple and Nvidia say last quarter?", AS_OF, Optional.empty()))
                .isEmpty();
        assertThat(PeriodResolver.resolve("Did they issue bonds in November?", AS_OF, Optional.empty()))
                .hasValueSatisfying(w -> assertThat(w.from()).isEqualTo(LocalDate.parse("2026-11-01")));
        assertThat(PeriodResolver.resolve("Sales in the December quarter?", AS_OF, Optional.empty()))
                .hasValueSatisfying(w -> assertThat(w.kind()).isEqualTo(Kind.REPORTED));
    }

    @Test
    void the_month_quarter_is_masked_so_its_month_is_not_read_again_and_the_phrase_is_kept() {
        assertThat(PeriodResolver.resolve("Sales in the December quarter?", AS_OF, CALENDAR))
                .hasValueSatisfying(w -> assertThat(w.phrase()).isEqualTo("december quarter"));
    }

    @Test
    void a_reported_window_never_reaches_past_as_of() {
        LocalDate early = LocalDate.parse("2026-10-05");

        assertThat(PeriodResolver.resolve("the third quarter", early, CALENDAR))
                .hasValueSatisfying(w -> assertThat(w.until()).isEqualTo(early));
        assertThat(PeriodResolver.resolve("the third quarter", LocalDate.parse("2026-09-30"), CALENDAR))
                .hasValueSatisfying(w -> assertThat(w.from()).isEqualTo(LocalDate.parse("2025-10-01")));
    }
}
