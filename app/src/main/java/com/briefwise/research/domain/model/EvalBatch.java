package com.briefwise.research.domain.model;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;

/**
 * The outcome of one eval batch on the Message Batches API (ADR 0040). Only a {@link Completed} batch is scored: a
 * refused one never ran, an incomplete one is not scored even if some requests were billed (they are recorded).
 *
 * @param <T> the result per request
 */
public sealed interface EvalBatch<T> {

    /**
     * @param results by request key; a request without a result is missing from the map
     * @param costUsd every recorded result at the batch price
     */
    record Completed<T>(String batchId, String model, String promptVersion, Map<String, T> results,
                        BigDecimal costUsd) implements EvalBatch<T> {

        public Completed {
            Objects.requireNonNull(batchId, "batchId");
            Objects.requireNonNull(model, "model");
            Objects.requireNonNull(promptVersion, "promptVersion");
            results = Map.copyOf(results);
            Objects.requireNonNull(costUsd, "costUsd");
        }
    }

    /** Not submitted: budget, no Anthropic model, nothing to do. */
    record Refused<T>(String reason) implements EvalBatch<T> {
    }

    /** Submitted but not ended in time (cancelled); {@code batchId} to fetch the results by hand. */
    record Incomplete<T>(String batchId, String reason) implements EvalBatch<T> {
    }
}
