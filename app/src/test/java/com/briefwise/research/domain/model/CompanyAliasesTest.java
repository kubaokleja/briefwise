package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.shared.domain.model.Ticker;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CompanyAliasesTest {

    private static final CompanyAliases ALIASES = new CompanyAliases(Map.of(
            new Ticker("AAPL"), List.of("Apple"),
            new Ticker("JNJ"), List.of("Johnson & Johnson", "J&J"),
            new Ticker("KO"), List.of("Coca-Cola"),
            new Ticker("BAC"), List.of("Bank of America"),
            new Ticker("COST"), List.of("Costco"),
            new Ticker("V"), List.of("Visa")));

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            What pushed Apple's product margins up?           | AAPL
            how is apple doing                                | AAPL
            Is J&J still booking costs for the lawsuits?      | JNJ
            How exposed is johnson  &  johnson to tariffs?    | JNJ
            Did a hacking incident disrupt Coca-Cola?         | KO
            What did Bank of America report?                  | BAC
            Why is AAPL down?                                 | AAPL
            Visa volumes                                      | V
            Compare Apple and J&J                             | AAPL JNJ
            """)
    void names_and_long_symbols_are_found_as_whole_words(String text, String tickers) {
        assertThat(ALIASES.mentioned(text)).extracting(Ticker::symbol)
                .containsExactlyInAnyOrder(tickers.split(" "));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            Pineapple prices rose
            Why is aapl down?
            What will it cost?
            Coke and KO
            v-shaped recovery
            AJ&JB filed nothing
            """)
    void substrings_lower_case_symbols_and_short_symbols_never_match(String text) {
        assertThat(ALIASES.mentioned(text)).isEmpty();
    }

    @Test
    void no_aliases_find_nothing() {
        assertThat(CompanyAliases.none().mentioned("Apple AAPL")).isEmpty();
    }
}
