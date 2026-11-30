package com.briefwise.research.domain.model;

import java.time.LocalDate;
import java.util.Objects;

/**
 * The filing dates a period phrase of a question maps to (ADR 0037), both inclusive. {@code REPORTED}: a completed
 * quarter or fiscal year, filed after it ends (earnings 8-K, 10-Q, 10-K). {@code EVENT}: something that happened in
 * a month, season or the current period, filed while or just after it happens (8-K within 4 business days).
 * {@code phrase} is the matched text, for logs and the eval report.
 */
public record PeriodWindow(LocalDate from, LocalDate until, Kind kind, String phrase) {

    public enum Kind { REPORTED, EVENT }

    public PeriodWindow {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(until, "until");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(phrase, "phrase");
        if (until.isBefore(from)) {
            throw new IllegalArgumentException("until " + until + " is before from " + from);
        }
    }

    /** Same dates (the phrase and kind are how they were found). */
    boolean sameDates(PeriodWindow other) {
        return from.equals(other.from) && until.equals(other.until);
    }
}
