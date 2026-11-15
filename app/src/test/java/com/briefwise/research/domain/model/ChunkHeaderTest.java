package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ChunkHeaderTest {

    private static final Ticker AAPL = new Ticker("AAPL");
    private static final LocalDate FILED = LocalDate.parse("2026-11-03");

    @Test
    void item_header_names_ticker_form_date_item_and_title_without_trailing_dot() {
        assertThat(ChunkHeader.of(AAPL, FilingType.TEN_K, FILED, "1A", " Risk Factors. "))
                .isEqualTo("AAPL 10-K filed 2026-11-03. Item 1A: Risk Factors");
        assertThat(ChunkHeader.of(AAPL, FilingType.TEN_Q, FILED, "II-1A", "RISK FACTORS"))
                .isEqualTo("AAPL 10-Q filed 2026-11-03. Item II-1A: RISK FACTORS");
    }

    @Test
    void exhibit_header_does_not_repeat_a_title_equal_to_its_label() {
        assertThat(ChunkHeader.of(AAPL, FilingType.EIGHT_K, FILED, "EX-99.1", "Exhibit 99.1"))
                .isEqualTo("AAPL 8-K filed 2026-11-03. Exhibit 99.1");
        assertThat(ChunkHeader.of(AAPL, FilingType.EIGHT_K, FILED, "2.02", ""))
                .isEqualTo("AAPL 8-K filed 2026-11-03. Item 2.02");
    }
}
