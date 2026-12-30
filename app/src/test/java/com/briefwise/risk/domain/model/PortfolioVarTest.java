package com.briefwise.risk.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class PortfolioVarTest {

    private static final LocalDate START = LocalDate.parse("2026-01-01");

    /** Prices that move by {@code +move, -move, +move, ...} from 100. */
    private static NavigableMap<LocalDate, Double> zigzag(int days, double move) {
        NavigableMap<LocalDate, Double> closes = new TreeMap<>();
        double close = 100;
        for (int i = 0; i <= days; i++) {
            closes.put(START.plusDays(i), close);
            close *= 1 + (i % 2 == 0 ? move : -move);
        }
        return closes;
    }

    @Test
    void a_constant_daily_swing_gives_that_volatility_and_the_normal_quantile() {
        PortfolioVar var = PortfolioVar.of(Map.of("A", 1.0), Map.of("A", zigzag(100, 0.01))).orElseThrow();

        assertThat(var.predictedVol()).isCloseTo(0.01, within(1e-12));
        assertThat(var.var95()).isCloseTo(0.016448536269514722, within(1e-12));
        assertThat(var.observations()).isEqualTo(100);
        assertThat(var.asOf()).isEqualTo(START.plusDays(100));
    }

    @Test
    void holdings_that_move_against_each_other_cancel_out() {
        PortfolioVar var = PortfolioVar.of(Map.of("A", 0.5, "B", 0.5),
                Map.of("A", zigzag(100, 0.01), "B", zigzag(100, -0.01))).orElseThrow();

        assertThat(var.var95()).isCloseTo(0, within(1e-12));
    }

    @Test
    void only_days_that_every_holding_has_count_and_too_few_give_no_figure() {
        assertThat(PortfolioVar.of(Map.of("A", 0.5, "B", 0.5),
                Map.of("A", zigzag(100, 0.01), "B", zigzag(59, 0.01)))).isEmpty();
        assertThat(PortfolioVar.of(Map.of("A", 1.0), Map.of())).isEmpty();
        assertThat(PortfolioVar.of(Map.<String, Double>of(), Map.of())).isEmpty();
        assertThat(PortfolioVar.of(Map.of("A", 1.0), Map.of("A", zigzag(60, 0.01)))).isPresent();
    }
}
