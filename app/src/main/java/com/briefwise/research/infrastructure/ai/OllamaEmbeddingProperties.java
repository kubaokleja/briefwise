package com.briefwise.research.infrastructure.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Live document embeddings with Ollama (ADR 0028), used when {@code briefwise.research.embedding.source=ollama}.
 * {@code model} and the task prefixes live in {@code application.yml} only. {@code dimensions} must match
 * {@code research_chunks.embedding} (V19). {@code batch-size} texts go in one {@code /api/embed} call;
 * {@code read-timeout} covers one batch on a CPU. 5xx and I/O errors are retried (ADR 0005); an input over the
 * model's context fails ({@code truncate: false}). {@code feature} names the budget entry (cost 0 locally).
 * {@code request-dimensions: true} sends {@code dimensions} to Ollama, which cuts a Matryoshka model's longer
 * native vector (qwen3-embedding: 1,024) to that size; off by default, since nomic's native size is 768.
 */
@Validated
@ConfigurationProperties("briefwise.research.embedding")
record OllamaEmbeddingProperties(@NotBlank String model,
                                 @DefaultValue("768") @Positive int dimensions,
                                 @DefaultValue("false") boolean requestDimensions,
                                 @NotNull String documentPrefix,
                                 @DefaultValue("research-embedding") @NotBlank String feature,
                                 @Valid @DefaultValue Ollama ollama) {

    record Ollama(@DefaultValue("http://localhost:11434") @NotBlank String baseUrl,
                  @DefaultValue("16") @Positive int batchSize,
                  @DefaultValue("5s") @NotNull Duration connectTimeout,
                  @DefaultValue("120s") @NotNull Duration readTimeout,
                  @DefaultValue("2") @PositiveOrZero int maxRetries,
                  @DefaultValue("1s") @NotNull Duration retryDelay,
                  @DefaultValue("5m") @NotBlank String keepAlive) {}
}
