package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.shared.domain.model.Ticker;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SearchQueryTest {

    @Test
    void text_is_stripped_and_filters_are_copied() {
        Set<Ticker> tickers = new HashSet<>(Set.of(new Ticker("AAPL")));
        SearchQuery query = new SearchQuery("  Why is AAPL down?  ", tickers, Set.of(), null, 5);
        tickers.add(new Ticker("MSFT"));

        assertThat(query.text()).isEqualTo("Why is AAPL down?");
        assertThat(query.tickers()).containsExactly(new Ticker("AAPL"));
        assertThat(query.filedFrom()).isEqualTo(Optional.empty());
        assertThat(query.withTickers(Set.of()).tickers()).isEmpty();
    }

    @Test
    void blank_or_too_long_text_is_rejected() {
        assertThatThrownBy(() -> SearchQuery.of(" \n ", 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SearchQuery.of("x".repeat(SearchQuery.MAX_TEXT_LENGTH + 1), 5))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at most 1000");
        assertThat(SearchQuery.of("x".repeat(SearchQuery.MAX_TEXT_LENGTH), 5).text()).hasSize(1_000);
    }

    @Test
    void top_k_is_between_one_and_twenty() {
        assertThatThrownBy(() -> SearchQuery.of("q", 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SearchQuery.of("q", 21)).isInstanceOf(IllegalArgumentException.class);
        assertThat(SearchQuery.of("q", 20).topK()).isEqualTo(20);
    }
}
