package com.briefwise.research.domain.model;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * How well the LLM judge agrees with human labels on the same claims (ADR 0040, DESIGN 10 calibration).
 * <ul>
 *   <li>{@code percentAgreement}: share of claims with the same verdict.</li>
 *   <li>{@code kappa}: Cohen's kappa, agreement corrected for chance: {@code (po - pe) / (1 - pe)}, where {@code po}
 *       is the observed agreement and {@code pe} the agreement expected if both raters labelled at random with their
 *       own label frequencies. 1 is perfect, 0 is chance level; >= 0.6 counts as substantial.</li>
 * </ul>
 */
public record JudgeAgreement(int pairs, double percentAgreement, double kappa) {

    /** The kappa at which the judge's floors start to gate CI (ADR 0040). */
    public static final double CALIBRATED_KAPPA = 0.6;

    public record Pair(JudgeVerdict human, JudgeVerdict judge) {

        public Pair {
            Objects.requireNonNull(human, "human");
            Objects.requireNonNull(judge, "judge");
        }
    }

    public static JudgeAgreement of(List<Pair> pairs) {
        if (pairs.isEmpty()) {
            throw new IllegalArgumentException("no labelled claims to compare");
        }
        int n = pairs.size();
        Map<JudgeVerdict, Integer> human = new EnumMap<>(JudgeVerdict.class);
        Map<JudgeVerdict, Integer> judge = new EnumMap<>(JudgeVerdict.class);
        int same = 0;
        for (Pair p : pairs) {
            human.merge(p.human(), 1, Integer::sum);
            judge.merge(p.judge(), 1, Integer::sum);
            if (p.human() == p.judge()) {
                same++;
            }
        }
        double observed = (double) same / n;
        double expected = 0;
        for (JudgeVerdict v : JudgeVerdict.values()) {
            expected += (human.getOrDefault(v, 0) / (double) n) * (judge.getOrDefault(v, 0) / (double) n);
        }
        double kappa = expected >= 1 ? (observed >= 1 ? 1 : 0) : (observed - expected) / (1 - expected);
        return new JudgeAgreement(n, observed, kappa);
    }

    public boolean calibrated() {
        return kappa >= CALIBRATED_KAPPA;
    }
}
