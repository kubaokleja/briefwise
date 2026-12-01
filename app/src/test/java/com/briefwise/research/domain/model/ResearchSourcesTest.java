package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.shared.domain.model.SourceType;
import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ResearchSourcesTest {

    private static SourceContent content(String ref, Double similarity) {
        return new SourceContent(ref, "label " + ref, "text of " + ref, Optional.ofNullable(similarity));
    }

    @Test
    void numbers_the_move_then_news_then_filings() {
        ResearchSources sources = ResearchSources.of(Optional.of(content("m", null)),
                List.of(content("n1", null), content("n2", null)), List.of(content("c1", 0.6), content("c2", 0.7)));

        assertThat(sources.all()).extracting(ResearchSource::id).containsExactly("M1", "N1", "N2", "F1", "F2");
        assertThat(sources.all()).extracting(ResearchSource::type).containsExactly(SourceType.MARKET_DATA,
                SourceType.NEWS, SourceType.NEWS, SourceType.FILING, SourceType.FILING);
        assertThat(sources.byId("F2").map(ResearchSource::sourceRef)).contains("c2");
        assertThat(sources.byId("N3")).isEmpty();
        assertThat(sources.topSimilarity()).hasValue(0.7);
    }

    @Test
    void without_filings_there_is_no_similarity() {
        ResearchSources sources = ResearchSources.of(Optional.empty(), List.of(content("n1", null)), List.of());

        assertThat(sources.topSimilarity()).isEmpty();
        assertThat(ResearchSources.of(Optional.empty(), List.of(), List.of()).isEmpty()).isTrue();
    }

    @Test
    void caps_news_and_filings() {
        assertThatThrownBy(() -> ResearchSources.of(Optional.empty(),
                Collections.nCopies(4, content("n", null)), List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ResearchSources.of(Optional.empty(), List.of(),
                Collections.nCopies(6, content("c", 0.5)))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void an_id_must_fit_its_type() {
        assertThatThrownBy(() -> new ResearchSource("N1", SourceType.FILING, "c", "l", "t", Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void the_daily_move_is_one_quotable_sentence_without_signs() {
        SourceContent move = SourceContent.dailyMove(new Ticker("AAPL"), LocalDate.parse("2026-11-27"),
                new BigDecimal("189.50"), new BigDecimal("193.98"), new BigDecimal("-4.48"),
                new BigDecimal("-2.3096"));

        assertThat(move.text()).isEqualTo(
                "AAPL closed at 189.50 on 2026-11-27, down 4.48 (2.31%) from the previous close of 193.98.");
        assertThat(move.sourceRef()).isEqualTo("AAPL:2026-11-27");
    }

    @Test
    void stored_amounts_lose_their_padding_zeros_but_keep_two_decimals() {
        SourceContent move = SourceContent.dailyMove(new Ticker("AAPL"), LocalDate.parse("2026-11-27"),
                new BigDecimal("190.000000"), new BigDecimal("212.345600"), new BigDecimal("-22.345600"),
                new BigDecimal("-10.5232"));

        assertThat(move.text()).isEqualTo("AAPL closed at 190.00 on 2026-11-27, down 22.3456 (10.52%) from the "
                + "previous close of 212.3456.");
    }

    @Test
    void a_flat_day_says_unchanged() {
        SourceContent move = SourceContent.dailyMove(new Ticker("KO"), LocalDate.parse("2026-11-27"),
                new BigDecimal("70.00"), new BigDecimal("70.00"), BigDecimal.ZERO, BigDecimal.ZERO);

        assertThat(move.text()).isEqualTo("KO closed at 70.00 on 2026-11-27, unchanged from the previous close of "
                + "70.00.");
    }
}
