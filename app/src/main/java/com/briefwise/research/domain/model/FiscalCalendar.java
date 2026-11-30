package com.briefwise.research.domain.model;

import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.util.Objects;

/**
 * A company's fiscal calendar by the month its fiscal year ends (ADR 0037). Quarters end every third month counted
 * back from it; a fiscal year is named by the calendar year it ends in (Apple's fiscal 2026 ends in September 2026,
 * Nvidia's in January 2026). Periods are whole months: a 52/53-week quarter ending on 27 June counts as June.
 */
public record FiscalCalendar(Month yearEnd) {

    /** Calendar quarters and years. */
    public static final FiscalCalendar CALENDAR = new FiscalCalendar(Month.DECEMBER);

    /** A 52/53-week year can end in the first days of the next month: those count as the month before. */
    static final int EARLY_DAYS = 7;

    public FiscalCalendar {
        Objects.requireNonNull(yearEnd, "yearEnd");
    }

    /** From the period of report of an annual report (10-K): its month, or the month before for days 1 to 7. */
    public static FiscalCalendar fromAnnualPeriodEnd(LocalDate periodEnd) {
        LocalDate date = periodEnd.getDayOfMonth() <= EARLY_DAYS ? periodEnd.minusMonths(1) : periodEnd;
        return new FiscalCalendar(date.getMonth());
    }

    /** The last day of fiscal quarter {@code quarter} (1 to 4) of fiscal year {@code fiscalYear}. */
    public LocalDate quarterEnd(int fiscalYear, int quarter) {
        if (quarter < 1 || quarter > 4) {
            throw new IllegalArgumentException("quarter must be 1 to 4: " + quarter);
        }
        return YearMonth.of(fiscalYear, yearEnd).minusMonths(3L * (4 - quarter)).atEndOfMonth();
    }

    /** The last day of fiscal year {@code fiscalYear}. */
    public LocalDate yearEndDate(int fiscalYear) {
        return YearMonth.of(fiscalYear, yearEnd).atEndOfMonth();
    }

    /** The fiscal year {@code date} falls in. */
    public int fiscalYearOf(LocalDate date) {
        return date.getMonthValue() <= yearEnd.getValue() ? date.getYear() : date.getYear() + 1;
    }

    /** The end of the latest fiscal quarter that ended before {@code date}. */
    public LocalDate lastQuarterEndBefore(LocalDate date) {
        YearMonth month = YearMonth.from(date);
        while (!isQuarterEnd(month.getMonth()) || !month.atEndOfMonth().isBefore(date)) {
            month = month.minusMonths(1);
        }
        return month.atEndOfMonth();
    }

    /** The first day of the fiscal year that ends on {@code yearEndDate}'s month. */
    static LocalDate yearStart(LocalDate yearEndDate) {
        return YearMonth.from(yearEndDate).minusMonths(11).atDay(1);
    }

    /** The first day of the quarter that ends on {@code quarterEnd}'s month. */
    static LocalDate quarterStart(LocalDate quarterEnd) {
        return YearMonth.from(quarterEnd).minusMonths(2).atDay(1);
    }

    private boolean isQuarterEnd(Month month) {
        return Math.floorMod(month.getValue() - yearEnd.getValue(), 3) == 0;
    }
}
