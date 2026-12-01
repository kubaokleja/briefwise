package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class GroundingTest {

    @Test
    void numbers_ignore_signs_symbols_and_trailing_zeros() {
        assertThat(Grounding.numbers("Shares fell -2.31% to $189.50, a 4.480 drop."))
                .containsExactly("2.31", "189.5", "4.48");
    }

    @Test
    void thousands_separators_are_one_number() {
        assertThat(Grounding.numbers("Revenue was $94,930 million and 1,234,567 units.")).containsExactly("94930",
                "1234567");
    }

    @Test
    void form_names_quarters_and_ordinals_are_not_numbers() {
        assertThat(Grounding.numbers("The 10-K and 8-K for Q3 FY2025, its 3rd filing")).isEmpty();
    }

    @Test
    void a_unit_after_the_number_does_not_hide_it() {
        assertThat(Grounding.numbers("a $4bn buyback over 12 months")).containsExactly("4", "12");
    }

    @Test
    void dates_give_their_parts() {
        assertThat(Grounding.numbers("filed 2026-10-31")).containsExactly("2026", "10", "31");
    }

    @Test
    void normalise_makes_typography_and_case_plain() {
        assertThat(Grounding.normalise("Apple’s  “Services” — Revenue grew"))
                .isEqualTo("apple's \"services\" - revenue grew");
    }

    @Test
    void a_quote_loses_surrounding_quote_marks_ellipses_and_end_punctuation() {
        assertThat(Grounding.normaliseQuote("“…net sales increased 6%.”"))
                .isEqualTo("net sales increased 6%");
    }
}
