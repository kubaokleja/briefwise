package com.briefwise.portfolio.domain.model;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PositionTest {

    private static final Ticker AAPL = new Ticker("AAPL");

    @Test
    void rejects_non_positive_quantity() {
        assertThatThrownBy(() -> new Position(AAPL, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
