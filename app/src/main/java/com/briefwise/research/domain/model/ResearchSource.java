package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Citation;
import com.briefwise.shared.domain.model.SourceType;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * One source supplied to the research answer (ADR 0038, A2), with the short id the model cites: {@code M1} for the
 * daily move, {@code N1..} for news, {@code F1..} for filing passages. {@code text} is exactly what the model sees, so
 * the validator checks quotes and numbers against the same text.
 *
 * @param sourceRef  the stored object: news item id, chunk id, or {@code TICKER:date} for the move
 * @param label      where the source is, for the RM ("AAPL 10-K 2026-10-31, Item 7"), the citation locator
 * @param similarity the retrieval similarity of a filing passage; empty for news and the move
 * @param url        the filing document on EDGAR or the news article, for the RM only (never in the prompt); empty
 *                   for the move and for answers stored before it existed
 */
public record ResearchSource(String id, SourceType type, String sourceRef, String label, String text,
                             Optional<Double> similarity, Optional<String> url) {

    private static final Pattern ID = Pattern.compile("[MNF][1-9][0-9]?");

    public ResearchSource {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(sourceRef, "sourceRef");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(similarity, "similarity");
        Objects.requireNonNull(url, "url");
        if (!ID.matcher(id).matches() || prefix(type) != id.charAt(0)) {
            throw new IllegalArgumentException("Source id " + id + " does not fit type " + type);
        }
        if (text.isBlank()) {
            throw new IllegalArgumentException("Source " + id + " has no text");
        }
    }

    /** A source without a link (tests). */
    public ResearchSource(String id, SourceType type, String sourceRef, String label, String text,
                          Optional<Double> similarity) {
        this(id, type, sourceRef, label, text, similarity, Optional.empty());
    }

    /** The id letter of a source type. */
    public static char prefix(SourceType type) {
        return switch (type) {
            case MARKET_DATA -> 'M';
            case NEWS -> 'N';
            case FILING -> 'F';
            case RISK_FORECAST -> throw new IllegalArgumentException("Risk forecasts are not a research source yet");
        };
    }

    /** The citation of a kept claim that relies on this source, with the claim's quote as the excerpt. */
    public Citation citation(String quote) {
        return new Citation(type, sourceRef, label, quote);
    }
}
