package com.briefwise.market.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class HistoryCheckTest {

    private static DailyPrice price(String date, String close) {
        return new DailyPrice(LocalDate.parse(date), new BigDecimal(close), 1);
    }

    @Test
    void a_longer_history_with_other_values_is_accepted() {
        assertThat(HistoryCheck.missing(List.of(price("2026-10-15", "10"), price("2026-10-16", "11")),
                List.of(price("2026-10-15", "9"), price("2026-10-16", "10"), price("2026-10-19", "11")))).isEmpty();
    }

    @Test
    void an_empty_store_accepts_anything() {
        assertThat(HistoryCheck.missing(List.of(), List.of(price("2026-10-16", "11")))).isEmpty();
    }

    @Test
    void a_history_that_lacks_stored_dates_is_refused_with_the_dates() {
        assertThat(HistoryCheck.missing(List.of(price("2026-10-15", "10"), price("2026-10-16", "11")),
                List.of(price("2026-10-19", "11"))))
                .hasValueSatisfying(why -> assertThat(why).contains("2 stored dates", "2026-10-15", "2026-10-16"));
    }
}
