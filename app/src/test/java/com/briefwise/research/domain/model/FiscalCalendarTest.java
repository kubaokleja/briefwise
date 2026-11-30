package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.Month;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class FiscalCalendarTest {

    private static final FiscalCalendar APPLE = new FiscalCalendar(Month.SEPTEMBER);
    private static final FiscalCalendar NVIDIA = new FiscalCalendar(Month.JANUARY);

    @ParameterizedTest
    @CsvSource({
            "2026-09-26, SEPTEMBER",   // Apple, last Saturday of September
            "2026-01-25, JANUARY",     // Nvidia
            "2025-12-28, DECEMBER",    // J&J
            "2026-02-01, JANUARY",     // a 53-week year ending in the first days of the next month
            "2026-07-07, JUNE",
            "2026-07-08, JULY"})
    void the_year_end_month_comes_from_the_annual_period_of_report(LocalDate periodEnd, Month month) {
        assertThat(FiscalCalendar.fromAnnualPeriodEnd(periodEnd).yearEnd()).isEqualTo(month);
    }

    @Test
    void quarters_end_every_third_month_back_from_the_year_end() {
        assertThat(APPLE.quarterEnd(2026, 3)).isEqualTo(LocalDate.parse("2026-06-30"));
        assertThat(APPLE.quarterEnd(2026, 1)).isEqualTo(LocalDate.parse("2025-12-31"));
        assertThat(NVIDIA.quarterEnd(2027, 1)).isEqualTo(LocalDate.parse("2026-04-30"));
        assertThat(FiscalCalendar.CALENDAR.quarterEnd(2026, 4)).isEqualTo(LocalDate.parse("2026-12-31"));
        assertThatThrownBy(() -> APPLE.quarterEnd(2026, 5)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void a_fiscal_year_is_named_by_the_calendar_year_it_ends_in() {
        assertThat(APPLE.fiscalYearOf(LocalDate.parse("2026-09-30"))).isEqualTo(2026);
        assertThat(APPLE.fiscalYearOf(LocalDate.parse("2026-10-01"))).isEqualTo(2027);
        assertThat(NVIDIA.fiscalYearOf(LocalDate.parse("2026-01-31"))).isEqualTo(2026);
        assertThat(NVIDIA.fiscalYearOf(LocalDate.parse("2026-02-01"))).isEqualTo(2027);
        assertThat(APPLE.yearEndDate(2026)).isEqualTo(LocalDate.parse("2026-09-30"));
        assertThat(FiscalCalendar.yearStart(APPLE.yearEndDate(2027))).isEqualTo(LocalDate.parse("2026-10-01"));
    }

    @Test
    void the_last_quarter_end_is_strictly_before_the_date() {
        assertThat(FiscalCalendar.CALENDAR.lastQuarterEndBefore(LocalDate.parse("2026-09-30")))
                .isEqualTo(LocalDate.parse("2026-06-30"));
        assertThat(FiscalCalendar.CALENDAR.lastQuarterEndBefore(LocalDate.parse("2026-10-01")))
                .isEqualTo(LocalDate.parse("2026-09-30"));
        assertThat(NVIDIA.lastQuarterEndBefore(LocalDate.parse("2026-11-29")))
                .isEqualTo(LocalDate.parse("2026-10-31"));
        assertThat(FiscalCalendar.quarterStart(LocalDate.parse("2026-10-31")))
                .isEqualTo(LocalDate.parse("2026-08-01"));
    }
}
