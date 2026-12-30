package com.briefwise.portfolio.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import java.util.Objects;

/** A holding: how many units of a ticker. Its weight depends on prices, so it is derived (ADR 0042), not stored. */
public record Position(Ticker ticker, BigDecimal quantity) {

    public Position {
        Objects.requireNonNull(ticker, "ticker");
        Objects.requireNonNull(quantity, "quantity");
        if (quantity.signum() <= 0) {
            throw new IllegalArgumentException("Quantity must be positive: " + quantity);
        }
    }
}
