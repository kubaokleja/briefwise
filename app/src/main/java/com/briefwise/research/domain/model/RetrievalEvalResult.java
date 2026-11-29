package com.briefwise.research.domain.model;

/** A finished retrieval eval: the report and the gate's verdict on it. */
public record RetrievalEvalResult(RetrievalReport report, RetrievalGate.Result gate) {

    public boolean passed() {
        return gate.verdict().passed();
    }
}
