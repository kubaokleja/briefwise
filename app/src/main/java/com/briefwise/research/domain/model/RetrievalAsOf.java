package com.briefwise.research.domain.model;

import java.time.LocalDate;
import java.util.Objects;

/**
 * The "today" of the retrieval eval's query rewriting (ADR 0037, {@code briefwise.research.eval.as-of}): golden
 * questions such as "last quarter" were written on this date, so it is fixed, never the clock, and the run stays
 * reproducible.
 */
public record RetrievalAsOf(LocalDate date) {

    public RetrievalAsOf {
        Objects.requireNonNull(date, "date");
    }
}
