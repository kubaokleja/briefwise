package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

class ConfidencePolicyTest {

    private final ConfidencePolicy policy = new ConfidencePolicy(0.65, 0.50);

    @Test
    void most_claims_kept_and_a_strong_passage_is_high() {
        assertThat(policy.assess(4, 5, OptionalDouble.of(0.70))).isEqualTo(Confidence.HIGH);
    }

    @Test
    void middle_ground_is_medium() {
        assertThat(policy.assess(3, 5, OptionalDouble.of(0.70))).isEqualTo(Confidence.MEDIUM);
        assertThat(policy.assess(5, 5, OptionalDouble.of(0.60))).isEqualTo(Confidence.MEDIUM);
    }

    @Test
    void few_claims_kept_or_a_weak_best_passage_is_low() {
        assertThat(policy.assess(2, 5, OptionalDouble.of(0.90))).isEqualTo(Confidence.LOW);
        assertThat(policy.assess(5, 5, OptionalDouble.of(0.45))).isEqualTo(Confidence.LOW);
    }

    @Test
    void without_filing_passages_it_is_never_high() {
        assertThat(policy.assess(3, 3, OptionalDouble.empty())).isEqualTo(Confidence.MEDIUM);
        assertThat(policy.assess(1, 3, OptionalDouble.empty())).isEqualTo(Confidence.LOW);
    }

    @Test
    void rejects_nothing_kept_and_bad_thresholds() {
        assertThatThrownBy(() -> policy.assess(0, 3, OptionalDouble.of(0.7)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.assess(4, 3, OptionalDouble.of(0.7)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ConfidencePolicy(0.4, 0.5)).isInstanceOf(IllegalArgumentException.class);
    }
}
