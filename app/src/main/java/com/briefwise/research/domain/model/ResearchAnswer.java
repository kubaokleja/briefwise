package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * One research question and what the RM got back (ADR 0038), stored for audit and reload. Text for the RM only,
 * never for a client, so it carries no client disclaimer; it is marked AI-generated.
 *
 * <ul>
 *   <li>{@code ANSWERED}: at least one claim survived validation and the compliance check; a confidence is set.</li>
 *   <li>{@code NO_ANSWER}: "I don't know": no sources, no claim survived, or the model output stayed invalid after
 *       the re-ask ({@code fallback}).</li>
 *   <li>{@code REFUSED}: the question asks for a forecast or advice (refused before any LLM call), or the answer
 *       broke a compliance rule; {@code refusalRule} names the rule.</li>
 * </ul>
 *
 * {@code dropped} keeps the claims the validator removed, for audit and the answer eval.
 */
public record ResearchAnswer(UUID id, String question, List<Ticker> tickers, Status status, List<Claim> claims,
                             List<DroppedClaim> dropped, List<ResearchSource> sources,
                             Optional<Confidence> confidence, Optional<String> refusalRule, boolean fallback,
                             Optional<Generation> generation, Instant createdAt) {

    /** "I don't know", as shown to the RM. */
    public static final String NO_ANSWER_TEXT = "I don't know: the available sources do not support an answer.";

    /** Shown when the question or the answer is refused. */
    public static final String REFUSED_TEXT = "This question cannot be answered: research answers report what the "
            + "sources say and do not forecast prices or recommend investment actions.";

    public enum Status { ANSWERED, NO_ANSWER, REFUSED }

    /**
     * The LLM call behind the answer: model, prompt version and its {@code ai_generation_log} row (empty for a
     * replayed answer, which is not logged again, or if recording failed).
     */
    public record Generation(String model, String promptVersion, Optional<UUID> generationId) {

        public Generation {
            Objects.requireNonNull(model, "model");
            Objects.requireNonNull(promptVersion, "promptVersion");
            Objects.requireNonNull(generationId, "generationId");
        }
    }

    public ResearchAnswer {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(question, "question");
        tickers = List.copyOf(tickers);
        Objects.requireNonNull(status, "status");
        claims = List.copyOf(claims);
        dropped = List.copyOf(dropped);
        sources = List.copyOf(sources);
        Objects.requireNonNull(confidence, "confidence");
        Objects.requireNonNull(refusalRule, "refusalRule");
        Objects.requireNonNull(generation, "generation");
        Objects.requireNonNull(createdAt, "createdAt");
        boolean answered = status == Status.ANSWERED;
        if (answered != !claims.isEmpty() || answered != confidence.isPresent()) {
            throw new IllegalArgumentException("Only an ANSWERED answer has claims and a confidence: " + status);
        }
        if ((status == Status.REFUSED) != refusalRule.isPresent()) {
            throw new IllegalArgumentException("Only a REFUSED answer names a rule: " + status);
        }
        if (fallback && status != Status.NO_ANSWER) {
            throw new IllegalArgumentException("A fallback is a NO_ANSWER");
        }
    }

    /** The text shown to the RM: the kept claims in order, each followed by its source ids, or the fixed reply. */
    public String text() {
        return switch (status) {
            case ANSWERED -> claims.stream().map(c -> c.text() + " [" + String.join(", ", c.sourceIds()) + "]")
                    .collect(Collectors.joining(" "));
            case NO_ANSWER -> NO_ANSWER_TEXT;
            case REFUSED -> REFUSED_TEXT;
        };
    }

    /** True when the shown text came from the model (claims), false for the fixed replies. */
    public boolean aiGenerated() {
        return status == Status.ANSWERED;
    }
}
