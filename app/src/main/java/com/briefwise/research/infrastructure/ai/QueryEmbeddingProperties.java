package com.briefwise.research.infrastructure.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Query embeddings (ADR 0028, 0029). {@code provider} is {@code ollama} (live, {@code local} / {@code cloud}),
 * {@code replay} (recorded vectors in {@code query-replay-dir}: eval, CI, demo) or, in tests only, {@code hashing}.
 * Model, dimensions and the Ollama connection are the document keys: query and document vectors must come from the
 * same model. {@code query-feature} is the budget and generation-log entry of live query calls (cost 0 locally).
 * The directory is relative to {@code app/}.
 */
@Validated
@ConfigurationProperties("briefwise.research.embedding")
record QueryEmbeddingProperties(@NotBlank String model,
                                @DefaultValue("768") @Positive int dimensions,
                                @NotNull String queryPrefix,
                                @DefaultValue("ollama") @NotBlank String provider,
                                @DefaultValue("research-query") @NotBlank String queryFeature,
                                @DefaultValue("../evals/replay/embeddings") @NotBlank String queryReplayDir) {

    private static final Pattern UNSAFE = Pattern.compile("[^A-Za-z0-9._-]");

    /** {@code {query-replay-dir}/{model}.jsonl}; {@code :} and other unsafe characters become {@code _}. */
    Path fixtureFile(String forModel) {
        return Path.of(queryReplayDir).resolve(UNSAFE.matcher(forModel).replaceAll("_") + ".jsonl");
    }
}
