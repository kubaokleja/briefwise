package com.briefwise.research.infrastructure.config;

import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchQuery;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * {@code briefwise.research.*}. {@code ingest.lookback-days}: 8-Ks filed within this many days are ingested, and
 * 10-Qs too when a company has no 10-K yet (ADR 0025: the last 12 months). {@code chunking}: chunk size, overlap and
 * the minimum remainder in tokens, header included (ADR 0027); changing one re-chunks and re-embeds everything.
 * {@code search}: the default mode, hybrid candidates per side and the RRF constant (ADR 0036). {@code rewrite}:
 * deterministic query rewriting on or off, and the company names per ticker it looks for (ADR 0037). {@code answer}:
 * the sources and confidence of the cited answer (ADR 0038); its model call settings are in
 * {@code ResearchAnswerProperties} (same prefix, other keys).
 */
@Validated
@ConfigurationProperties("briefwise.research")
record ResearchProperties(@Valid @DefaultValue Ingest ingest, @Valid @DefaultValue Chunking chunking,
                          @Valid @DefaultValue Search search, @Valid @DefaultValue Rewrite rewrite,
                          @Valid @DefaultValue Answer answer) {

    /** {@code as-of}: pins the selection date (eval corpus, ADR 0035 update); empty = today. */
    record Ingest(@DefaultValue("365") @Positive int lookbackDays, Optional<LocalDate> asOf) {}

    record Chunking(@DefaultValue("512") @Positive int maxTokens,
                    @DefaultValue("64") @PositiveOrZero int overlapTokens,
                    @DefaultValue("100") @PositiveOrZero int minTailTokens) {}

    record Search(@DefaultValue("VECTOR") @NotNull SearchMode mode,
                  @DefaultValue("50") @Min(SearchQuery.MAX_TOP_K) int candidates,
                  @DefaultValue("60") @Positive int rrfK) {}

    /** {@code aliases}: ticker -> names, e.g. {@code JNJ: [Johnson & Johnson, J&J]}. */
    record Rewrite(@DefaultValue("false") boolean enabled, @DefaultValue Map<String, List<String>> aliases) {}

    /**
     * {@code news-window}: news published this long before now; {@code confidence}: top filing similarity thresholds
     * of {@code ConfidencePolicy}, from the retrieval eval of 2026-11-29 (answerable min 0.684, unanswerable max
     * 0.781).
     */
    record Answer(@DefaultValue("7d") @NotNull Duration newsWindow, @Valid @DefaultValue Confidence confidence) {}

    record Confidence(@DefaultValue("0.781") @DecimalMin("0") @DecimalMax("1") double highSimilarity,
                      @DefaultValue("0.684") @DecimalMin("0") @DecimalMax("1") double lowSimilarity) {}
}
