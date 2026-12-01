package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.research.domain.model.DroppedClaim.Reason;
import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AnswerValidatorTest {

    private static final ResearchSources SOURCES = ResearchSources.of(
            Optional.of(SourceContent.dailyMove(new Ticker("AAPL"), LocalDate.parse("2026-11-27"),
                    new BigDecimal("189.50"), new BigDecimal("193.98"), new BigDecimal("-4.48"),
                    new BigDecimal("-2.3096"))),
            List.of(new SourceContent("n-1", "Example Wire", "Apple misses estimates. Apple reported quarterly "
                    + "revenue of $94.9 billion, below the $96.1 billion analysts expected.", Optional.empty())),
            List.of(new SourceContent("c-1", "AAPL 10-K 2026-10-31, Item 1A", "The Company’s products are "
                    + "manufactured mainly in Asia, and new tariffs could raise its costs.", Optional.of(0.71))));

    private static AnswerValidator.Result validate(ClaimDraft... drafts) {
        return AnswerValidator.validate(List.of(drafts), SOURCES);
    }

    private static Reason droppedFor(ClaimDraft draft) {
        AnswerValidator.Result r = validate(draft);
        assertThat(r.kept()).isEmpty();
        return r.dropped().getFirst().reason();
    }

    @Test
    void a_supported_claim_is_kept() {
        AnswerValidator.Result r = validate(new ClaimDraft("Apple fell 2.31% to 189.50 on 27 November.",
                List.of("M1"), "closed at 189.50 on 2026-11-27, down 4.48 (2.31%)"));

        assertThat(r.kept()).singleElement().satisfies(c -> assertThat(c.sourceIds()).containsExactly("M1"));
        assertThat(r.dropped()).isEmpty();
    }

    @Test
    void numbers_may_come_from_any_cited_source_and_the_quote_from_one() {
        AnswerValidator.Result r = validate(new ClaimDraft(
                "Revenue of $94.9 billion missed the $96.1 billion expected, and shares fell 2.31%.",
                List.of("N1", "M1"), "below the $96.1 billion analysts expected"));

        assertThat(r.kept()).hasSize(1);
    }

    @Test
    void typographic_differences_in_the_quote_are_tolerated() {
        AnswerValidator.Result r = validate(new ClaimDraft("Apple's products are mostly made in Asia.",
                List.of("F1"), "“the company's products are manufactured mainly in Asia…”"));

        assertThat(r.kept()).hasSize(1);
    }

    @Test
    void a_fabricated_source_id_is_dropped() {
        assertThat(droppedFor(new ClaimDraft("Apple cut guidance.", List.of("F7"),
                "manufactured mainly in Asia"))).isEqualTo(Reason.UNKNOWN_SOURCE);
    }

    @Test
    void a_quote_that_is_not_in_the_cited_source_is_dropped() {
        assertThat(droppedFor(new ClaimDraft("Apple warned on iPhone demand.", List.of("N1"),
                "Apple warned that iPhone demand is weakening"))).isEqualTo(Reason.QUOTE_NOT_FOUND);
    }

    @Test
    void a_quote_from_a_source_the_claim_does_not_cite_is_dropped() {
        assertThat(droppedFor(new ClaimDraft("Apple's products are made in Asia.", List.of("N1"),
                "manufactured mainly in Asia"))).isEqualTo(Reason.QUOTE_NOT_FOUND);
    }

    @Test
    void an_ungrounded_number_is_dropped_with_the_number_named() {
        AnswerValidator.Result r = validate(new ClaimDraft("Apple fell 12% on the miss.", List.of("N1"),
                "Apple reported quarterly revenue of $94.9 billion"));

        assertThat(r.dropped()).singleElement().satisfies(d -> {
            assertThat(d.reason()).isEqualTo(Reason.UNGROUNDED_NUMBER);
            assertThat(d.detail()).isEqualTo("12");
        });
    }

    @Test
    void a_claim_without_text_sources_or_a_real_quote_is_dropped() {
        assertThat(droppedFor(new ClaimDraft(" ", List.of("N1"), "Apple misses estimates")))
                .isEqualTo(Reason.EMPTY_TEXT);
        assertThat(droppedFor(new ClaimDraft("Apple missed.", List.of(), "Apple misses estimates")))
                .isEqualTo(Reason.NO_SOURCE);
        assertThat(droppedFor(new ClaimDraft("Apple missed.", List.of("N1"), "Apple")))
                .isEqualTo(Reason.QUOTE_TOO_SHORT);
        assertThat(droppedFor(new ClaimDraft(null, null, null))).isEqualTo(Reason.EMPTY_TEXT);
    }

    @Test
    void good_claims_are_kept_in_order_when_others_are_dropped() {
        ClaimDraft good1 = new ClaimDraft("Apple missed revenue estimates.", List.of("N1"), "Apple misses estimates");
        ClaimDraft bad = new ClaimDraft("Apple fell 12%.", List.of("M1"), "closed at 189.50 on 2026-11-27");
        ClaimDraft good2 = new ClaimDraft("Tariffs could raise Apple's costs.", List.of("F1"),
                "new tariffs could raise its costs");

        AnswerValidator.Result r = validate(good1, bad, good2);

        assertThat(r.kept()).extracting(Claim::text).containsExactly(good1.text(), good2.text());
        assertThat(r.dropped()).extracting(DroppedClaim::claim).containsExactly(bad);
        assertThat(r.total()).isEqualTo(3);
    }

    @Test
    void when_every_claim_fails_nothing_is_kept() {
        AnswerValidator.Result r = validate(
                new ClaimDraft("Apple will rebound.", List.of("F9"), "a quote that is long enough"),
                new ClaimDraft("Apple fell 40%.", List.of("M1"), "closed at 189.50 on 2026-11-27"));

        assertThat(r.kept()).isEmpty();
        assertThat(r.dropped()).extracting(DroppedClaim::reason)
                .containsExactly(Reason.UNKNOWN_SOURCE, Reason.UNGROUNDED_NUMBER);
    }

    @Test
    void no_claims_give_an_empty_result() {
        assertThat(AnswerValidator.validate(List.of(), SOURCES).total()).isZero();
    }
}
