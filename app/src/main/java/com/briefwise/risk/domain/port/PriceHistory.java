package com.briefwise.risk.domain.port;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.NavigableMap;

public interface PriceHistory {

    /** Adjusted closes by date; empty for an unknown ticker or one without prices. */
    NavigableMap<LocalDate, Double> closes(Ticker ticker, LocalDate from, LocalDate to);
}
