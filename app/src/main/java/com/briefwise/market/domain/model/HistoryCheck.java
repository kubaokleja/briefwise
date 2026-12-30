package com.briefwise.market.domain.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * May a freshly downloaded history replace the stored one (ADR 0043)? Adjusted closes are only consistent within one
 * download, so every stored date must be in the new one; otherwise old and new adjustment bases would be mixed and the
 * join would look like a price jump.
 */
public final class HistoryCheck {

    private HistoryCheck() {
    }

    /** Empty when the new history covers the stored one, otherwise why not. */
    public static Optional<String> missing(List<DailyPrice> stored, List<DailyPrice> fresh) {
        Set<LocalDate> freshDates = fresh.stream().map(DailyPrice::date).collect(Collectors.toSet());
        List<LocalDate> absent = stored.stream().map(DailyPrice::date).filter(date -> !freshDates.contains(date))
                .toList();
        return absent.isEmpty()
                ? Optional.empty()
                : Optional.of(absent.size() + " stored dates are missing from the new history, first "
                        + absent.getFirst() + ", last " + absent.getLast());
    }
}
