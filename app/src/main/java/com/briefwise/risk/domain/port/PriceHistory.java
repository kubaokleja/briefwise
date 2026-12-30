package com.briefwise.risk.domain.port;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.NavigableMap;

public interface PriceHistory {

    /**
     * Adjusted closes by date; empty when there are none.
     *
     * @throws com.briefwise.shared.domain.exception.ResourceNotFoundException for an unknown ticker
     */
    NavigableMap<LocalDate, Double> closes(Ticker ticker, LocalDate from, LocalDate to);
}
