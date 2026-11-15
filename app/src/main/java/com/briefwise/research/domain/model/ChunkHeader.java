package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.Objects;

/**
 * The static metadata header put in front of a chunk when it is embedded (ADR 0027), e.g.
 * {@code AAPL 10-K filed 2026-10-31. Item 1A: Risk Factors}. A passage like "revenue fell 4 %" says nothing about
 * whose revenue or which report; the header gives the embedding that context. It is not stored in the chunk text,
 * which stays the clean passage a citation quotes.
 */
public final class ChunkHeader {

    private static final String EXHIBIT_PREFIX = "EX-";

    private ChunkHeader() {
    }

    public static String of(Ticker ticker, FilingType type, LocalDate filedAt, String itemId, String title) {
        Objects.requireNonNull(ticker, "ticker");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(filedAt, "filedAt");
        Objects.requireNonNull(itemId, "itemId");
        String label = itemId.startsWith(EXHIBIT_PREFIX)
                ? "Exhibit " + itemId.substring(EXHIBIT_PREFIX.length())
                : "Item " + itemId;
        String cleanTitle = title == null ? "" : title.strip().replaceAll("[.:]+$", "").strip();
        String section = cleanTitle.isEmpty() || cleanTitle.equalsIgnoreCase(label) ? label : label + ": " + cleanTitle;
        return ticker.symbol() + " " + type.form() + " filed " + filedAt + ". " + section;
    }
}
