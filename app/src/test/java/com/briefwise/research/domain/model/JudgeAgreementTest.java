package com.briefwise.research.domain.model;

import static com.briefwise.research.domain.model.JudgeVerdict.PARTIAL;
import static com.briefwise.research.domain.model.JudgeVerdict.SUPPORTED;
import static com.briefwise.research.domain.model.JudgeVerdict.UNSUPPORTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.briefwise.research.domain.model.JudgeAgreement.Pair;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class JudgeAgreementTest {

    /**
     * Human S S S S S S P P U U, judge S S S S S P P U U U: 8 of 10 agree (po 0.8). Marginals human 0.6/0.2/0.2,
     * judge 0.5/0.2/0.3, so pe = 0.30 + 0.04 + 0.06 = 0.40 and kappa = (0.8 - 0.4) / 0.6 = 0.667.
     */
    @Test
    void kappa_corrects_agreement_for_chance() {
        JudgeVerdict[] human = {SUPPORTED, SUPPORTED, SUPPORTED, SUPPORTED, SUPPORTED, SUPPORTED, PARTIAL, PARTIAL,
                UNSUPPORTED, UNSUPPORTED};
        JudgeVerdict[] judge = {SUPPORTED, SUPPORTED, SUPPORTED, SUPPORTED, SUPPORTED, PARTIAL, PARTIAL, UNSUPPORTED,
                UNSUPPORTED, UNSUPPORTED};
        List<Pair> pairs = new ArrayList<>();
        for (int i = 0; i < human.length; i++) {
            pairs.add(new Pair(human[i], judge[i]));
        }

        JudgeAgreement agreement = JudgeAgreement.of(pairs);

        assertThat(agreement.pairs()).isEqualTo(10);
        assertThat(agreement.percentAgreement()).isCloseTo(0.8, within(1e-9));
        assertThat(agreement.kappa()).isCloseTo(0.4 / 0.6, within(1e-9));
        assertThat(agreement.calibrated()).isTrue();
    }

    @Test
    void a_judge_that_always_says_supported_has_high_agreement_but_zero_kappa() {
        List<Pair> pairs = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            pairs.add(new Pair(SUPPORTED, SUPPORTED));
        }
        pairs.add(new Pair(UNSUPPORTED, SUPPORTED));

        JudgeAgreement agreement = JudgeAgreement.of(pairs);

        assertThat(agreement.percentAgreement()).isCloseTo(0.9, within(1e-9));
        assertThat(agreement.kappa()).isCloseTo(0.0, within(1e-9));   // po 0.9 = pe 0.9 x 1.0
        assertThat(agreement.calibrated()).isFalse();
    }

    @Test
    void identical_single_label_ratings_are_perfect_and_no_pairs_are_rejected() {
        assertThat(JudgeAgreement.of(List.of(new Pair(SUPPORTED, SUPPORTED))).kappa()).isEqualTo(1.0);
        assertThatThrownBy(() -> JudgeAgreement.of(List.of())).isInstanceOf(IllegalArgumentException.class);
    }
}
