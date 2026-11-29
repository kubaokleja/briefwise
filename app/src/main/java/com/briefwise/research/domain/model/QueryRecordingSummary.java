package com.briefwise.research.domain.model;

/**
 * Result of recording the golden-set query embeddings (ADR 0029): {@code questions} in the golden set, of which
 * {@code embedded} were new and sent to the model and {@code kept} were already recorded (their vectors are not
 * re-embedded, so the eval stays stable); {@code dropped} recordings no longer matched a question.
 */
public record QueryRecordingSummary(String model, String prefix, int questions, int embedded, int kept, int dropped) {
}
