package com.briefwise.risk.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class RiskForecastTest {

    private static final LocalDate DAY = LocalDate.parse("2026-10-16");

    private static RiskForecast forecast(double vol, double var95, double var99, LocalDate dataThrough) {
        return new RiskForecast(new Ticker("AAPL"), DAY, 1, vol, var95, var99, "garch", "v1", dataThrough);
    }

    @Test
    void a_forecast_on_older_prices_is_stale() {
        assertThat(forecast(0.01, 0.02, 0.03, DAY).isStale()).isFalse();
        assertThat(forecast(0.01, 0.02, 0.03, DAY.minusDays(1)).isStale()).isTrue();
    }

    @Test
    void impossible_figures_are_rejected() {
        assertThatThrownBy(() -> forecast(0, 0.02, 0.03, DAY)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> forecast(Double.NaN, 0.02, 0.03, DAY)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> forecast(0.01, 0.03, 0.02, DAY)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> forecast(0.01, 0.02, 0.03, DAY.plusDays(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
