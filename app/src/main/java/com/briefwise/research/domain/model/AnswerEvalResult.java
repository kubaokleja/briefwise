package com.briefwise.research.domain.model;

/** An answer eval run and its gate verdict (ADR 0040). */
public record AnswerEvalResult(AnswerEvalReport report, AnswerEvalGate.Result gate) {

    public boolean passed() {
        return gate.verdict().passed();
    }
}
