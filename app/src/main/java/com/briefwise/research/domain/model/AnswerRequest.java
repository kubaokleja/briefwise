package com.briefwise.research.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * One call to the answer model (ADR 0038): the RM's question and the numbered, already screened sources.
 * {@code answerId} is the stored answer's id, logged as the generation's subject.
 */
public record AnswerRequest(UUID answerId, String question, ResearchSources sources) {

    public AnswerRequest {
        Objects.requireNonNull(answerId, "answerId");
        Objects.requireNonNull(question, "question");
        Objects.requireNonNull(sources, "sources");
        if (question.isBlank()) {
            throw new IllegalArgumentException("No question");
        }
        if (sources.isEmpty()) {
            throw new IllegalArgumentException("Without sources there is nothing to answer from; do not call the model");
        }
    }
}
