package com.briefwise.risk.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class VolatilityPointTest {

    private static final LocalDate START = LocalDate.parse("2026-01-01");

    @Test
    void realised_volatility_needs_a_full_window_and_only_the_newest_days_are_returned() {
        NavigableMap<LocalDate, Double> closes = new TreeMap<>();
        double close = 100;
        for (int i = 0; i <= 30; i++) {
            closes.put(START.plusDays(i), close);
            close *= i % 2 == 0 ? 1.01 : 0.99;
        }

        List<VolatilityPoint> all = VolatilityPoint.series(closes, Map.of(), 100);

        assertThat(all).hasSize(31);
        assertThat(all.get(20).realisedVol()).isEmpty();
        assertThat(all.get(21).realisedVol()).hasValueSatisfying(v -> assertThat(v).isCloseTo(0.01, within(1e-12)));
        assertThat(VolatilityPoint.series(closes, Map.of(), 5)).extracting(VolatilityPoint::date)
                .containsExactlyElementsOf(all.subList(26, 31).stream().map(VolatilityPoint::date).toList());
    }
}
