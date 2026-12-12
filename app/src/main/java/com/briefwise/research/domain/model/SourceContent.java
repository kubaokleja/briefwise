package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * A source before it is numbered: what {@link ResearchSources#of} turns into a {@link ResearchSource}. See there for
 * the fields.
 */
public record SourceContent(String sourceRef, String label, String text, Optional<Double> similarity,
                            Optional<String> url) {

    public SourceContent {
        Objects.requireNonNull(sourceRef, "sourceRef");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(similarity, "similarity");
        Objects.requireNonNull(url, "url");
    }

    /** A source without a link (the daily move, tests). */
    public SourceContent(String sourceRef, String label, String text, Optional<Double> similarity) {
        this(sourceRef, label, text, similarity, Optional.empty());
    }

    /**
     * The daily move as one sentence the model can quote. Amounts with at least two decimals and no padding zeros
     * (stored as {@code NUMERIC(18, 6)}: 190.000000 reads 190.00, 12.345600 reads 12.3456), the percentage rounded to
     * two decimals; no signs ("down 4.48 (2.31%)"), so a claim's numbers match whichever way the model words the
     * direction.
     */
    public static SourceContent dailyMove(Ticker ticker, LocalDate date, BigDecimal close, BigDecimal previousClose,
                                          BigDecimal change, BigDecimal changePercent) {
        int sign = change.signum();
        String direction = sign < 0 ? "down" : sign > 0 ? "up" : "unchanged";
        String move = sign == 0 ? "unchanged"
                : direction + " " + amount(change.abs()) + " ("
                        + changePercent.abs().setScale(2, RoundingMode.HALF_UP).toPlainString() + "%)";
        String text = ticker.symbol() + " closed at " + amount(close) + " on " + date + ", " + move
                + " from the previous close of " + amount(previousClose) + ".";
        return new SourceContent(ticker.symbol() + ":" + date, ticker.symbol() + " daily close " + date, text,
                Optional.empty());
    }

    private static String amount(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.setScale(Math.max(2, stripped.scale()), RoundingMode.UNNECESSARY).toPlainString();
    }
}
