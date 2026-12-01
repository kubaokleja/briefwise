package com.briefwise.research.domain.model;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Text normalisation and number extraction for the answer validator (ADR 0038, A3; DESIGN 10 number grounding).
 * Deterministic, no model.
 */
public final class Grounding {

    /**
     * A number: digits with optional thousands commas and decimals. Not counted: digits glued to a letter before them
     * ({@code Q3}, {@code FY2025}), form names ({@code 10-K}, {@code 8-K}) and ordinals ({@code 3rd}). Signs,
     * currency symbols, percent signs and unit words ({@code bn}, {@code million}) are not part of the value, so
     * "-2.31%" and "down 2.31%" both give 2.31.
     */
    private static final Pattern NUMBER = Pattern.compile(
            "(?<![\\p{L}\\p{N}.,])(\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?(?!\\d|-\\p{L}|(?:st|nd|rd|th)\\b)");

    private static final Pattern SPACE = Pattern.compile("\\s+");
    private static final Pattern EDGE = Pattern.compile("^[\\s\"'.,;:…-]+|[\\s\"'.,;:…-]+$");

    private Grounding() {
    }

    /**
     * Lower case, Unicode compatibility form, typographic quotes and dashes made plain, whitespace collapsed.
     * Applied to both sides before a quote is looked up.
     */
    public static String normalise(String text) {
        String s = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replace('‘', '\'').replace('’', '\'').replace('“', '"').replace('”', '"')
                .replace('–', '-').replace('—', '-').replace(' ', ' ');
        return SPACE.matcher(s).replaceAll(" ").strip();
    }

    /** {@link #normalise} plus surrounding quote marks, ellipses and end punctuation removed: a quote as cited. */
    public static String normaliseQuote(String quote) {
        return EDGE.matcher(normalise(quote)).replaceAll("");
    }

    /** The values of the numbers in {@code text}, in order, as plain strings without trailing zeros (4.50 -> 4.5). */
    public static Set<String> numbers(String text) {
        Set<String> values = new LinkedHashSet<>();
        Matcher m = NUMBER.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC));
        while (m.find()) {
            values.add(new BigDecimal(m.group().replace(",", "")).stripTrailingZeros().toPlainString());
        }
        return values;
    }
}
