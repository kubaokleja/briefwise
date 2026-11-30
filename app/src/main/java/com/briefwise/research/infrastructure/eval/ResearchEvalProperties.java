package com.briefwise.research.infrastructure.eval;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The RAG eval (ADR 0034, 0035). {@code golden-path} is the golden set and {@code results-dir} gets
 * {@code latest.json} / {@code latest.md} and holds the committed {@code baseline.json}; both relative to {@code app/}
 * like the other research paths (the research jobs run from {@code app/}). {@code accept-new-baseline} turns a run
 * on another golden set from {@code NOT_COMPARABLE} into {@code BASELINE_ACCEPTED}; it never hides a regression.
 * {@code as-of} is the "today" of query rewriting in the eval (ADR 0037): the day the golden questions were written.
 */
@Validated
@ConfigurationProperties("briefwise.research.eval")
record ResearchEvalProperties(@DefaultValue("../evals/rag_golden.json") @NotBlank String goldenPath,
                              @DefaultValue("../evals/results/research-retrieval") @NotBlank String resultsDir,
                              @DefaultValue("false") boolean acceptNewBaseline,
                              @NotNull LocalDate asOf) {
}
