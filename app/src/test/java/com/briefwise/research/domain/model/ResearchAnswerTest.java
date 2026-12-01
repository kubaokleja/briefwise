package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.research.domain.model.ResearchAnswer.Status;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ResearchAnswerTest {

    private static final Claim CLAIM = new Claim("Apple missed revenue estimates.", List.of("N1", "M1"),
            "Apple misses estimates");

    private static ResearchAnswer answer(Status status, List<Claim> claims, Optional<Confidence> confidence,
                                         Optional<String> rule, boolean fallback) {
        return new ResearchAnswer(UUID.randomUUID(), "Why is Apple down?", List.of(new Ticker("AAPL")), status,
                claims, List.of(), List.of(), confidence, rule, fallback, Optional.empty(), Instant.EPOCH);
    }

    @Test
    void an_answer_shows_its_claims_with_source_ids() {
        ResearchAnswer a = answer(Status.ANSWERED, List.of(CLAIM), Optional.of(Confidence.MEDIUM),
                Optional.empty(), false);

        assertThat(a.text()).isEqualTo("Apple missed revenue estimates. [N1, M1]");
        assertThat(a.aiGenerated()).isTrue();
    }

    @Test
    void no_answer_and_refusal_show_fixed_text() {
        assertThat(answer(Status.NO_ANSWER, List.of(), Optional.empty(), Optional.empty(), true).text())
                .isEqualTo(ResearchAnswer.NO_ANSWER_TEXT);
        ResearchAnswer refused = answer(Status.REFUSED, List.of(), Optional.empty(), Optional.of("NO_FORECAST"),
                false);
        assertThat(refused.text()).isEqualTo(ResearchAnswer.REFUSED_TEXT);
        assertThat(refused.aiGenerated()).isFalse();
    }

    @Test
    void the_status_must_fit_claims_confidence_rule_and_fallback() {
        assertThatThrownBy(() -> answer(Status.ANSWERED, List.of(), Optional.of(Confidence.LOW), Optional.empty(),
                false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> answer(Status.ANSWERED, List.of(CLAIM), Optional.empty(), Optional.empty(),
                false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> answer(Status.NO_ANSWER, List.of(CLAIM), Optional.empty(), Optional.empty(),
                false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> answer(Status.REFUSED, List.of(), Optional.empty(), Optional.empty(), false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> answer(Status.ANSWERED, List.of(CLAIM), Optional.of(Confidence.LOW),
                Optional.empty(), true)).isInstanceOf(IllegalArgumentException.class);
    }
}
