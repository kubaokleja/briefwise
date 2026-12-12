package com.briefwise.research.domain.model;

import java.util.Objects;

/**
 * The configured gate of the answer eval (ADR 0040). Whether the judge floors gate is not configured: it follows from
 * the committed calibration ({@link JudgeCalibration#gates}).
 */
public record AnswerEvalPolicy(AnswerEvalGate.Floors floors, double maxDropPoints, boolean acceptNewBaseline) {

    public AnswerEvalPolicy {
        Objects.requireNonNull(floors, "floors");
        if (maxDropPoints < 0) {
            throw new IllegalArgumentException("maxDropPoints must not be negative: " + maxDropPoints);
        }
    }

    public AnswerEvalGate gate(boolean judgeGated) {
        return new AnswerEvalGate(floors, maxDropPoints, judgeGated, acceptNewBaseline);
    }
}
