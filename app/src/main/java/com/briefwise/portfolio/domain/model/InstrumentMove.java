package com.briefwise.portfolio.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * An instrument's latest close, the close before it and the change between them (in percent), from {@code market}.
 */
public record InstrumentMove(Ticker ticker, LocalDate date, BigDecimal close, BigDecimal previousClose,
                             BigDecimal changePercent) {

    public InstrumentMove {
        Objects.requireNonNull(ticker, "ticker");
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(close, "close");
        Objects.requireNonNull(previousClose, "previousClose");
        Objects.requireNonNull(changePercent, "changePercent");
    }
}
