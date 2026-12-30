package com.briefwise.portfolio.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** How a weight is derived from two amounts (ADR 0042): a fraction in (0, 1] with 6 decimals. */
final class Weights {

    static final int SCALE = 6;

    private Weights() {
    }

    static BigDecimal of(BigDecimal value, BigDecimal total) {
        return value.divide(total, SCALE, RoundingMode.HALF_UP);
    }
}
