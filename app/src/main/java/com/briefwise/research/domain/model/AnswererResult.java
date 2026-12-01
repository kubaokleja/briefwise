package com.briefwise.research.domain.model;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** What the answer model produced for one {@link AnswerRequest}. */
public sealed interface AnswererResult {

    /**
     * Structurally valid output: the claims as written, not yet validated against the sources ({@link AnswerValidator}
     * does that). Empty claims mean the model found no support: "I don't know". {@code generationId} is the log row,
     * empty for a replayed answer or if recording failed.
     */
    record Drafted(List<ClaimDraft> claims, String model, String promptVersion, Optional<UUID> generationId)
            implements AnswererResult {

        public Drafted {
            claims = List.copyOf(claims);
            Objects.requireNonNull(model, "model");
            Objects.requireNonNull(promptVersion, "promptVersion");
            Objects.requireNonNull(generationId, "generationId");
        }
    }

    /** No usable output after the re-ask, or a provider error: the answer is a flagged fallback "I don't know". */
    record Failed(String reason) implements AnswererResult {

        public Failed {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Not called, because no chat model is configured: research answers are off. Nothing is stored. (A used-up budget
     * and a replay miss are exceptions, see {@link com.briefwise.research.domain.port.ResearchAnswerer}.)
     */
    record Deferred(String reason) implements AnswererResult {

        public Deferred {
            Objects.requireNonNull(reason, "reason");
        }
    }
}
