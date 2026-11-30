package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Company names RMs write, per ticker (ADR 0037, {@code briefwise.research.rewrite.aliases}): "Apple", "J&J",
 * "Coca-Cola". A name matches as a whole word, case-insensitively, with any whitespace between its words. The ticker
 * symbol of a listed company also matches when it has at least {@value #MIN_SYMBOL_LENGTH} characters, only in
 * upper case ("AAPL"). Shorter symbols are ordinary words ("V", "KO", "PG"), so they never match on their own.
 */
public final class CompanyAliases {

    static final int MIN_SYMBOL_LENGTH = 3;

    /** Neither a letter, a digit nor {@code &} on either side: "J&J" is not found inside "AJ&JB". */
    private static final String BEFORE = "(?<![\\p{L}\\p{N}&])";
    private static final String AFTER = "(?![\\p{L}\\p{N}&])";

    private final Map<Ticker, List<Pattern>> patterns;

    public CompanyAliases(Map<Ticker, List<String>> aliases) {
        this.patterns = aliases.entrySet().stream().collect(Collectors.toUnmodifiableMap(Map.Entry::getKey,
                e -> patterns(e.getKey(), e.getValue())));
    }

    public static CompanyAliases none() {
        return new CompanyAliases(Map.of());
    }

    /** The tickers whose names or symbols occur in {@code text}. */
    public Set<Ticker> mentioned(String text) {
        return patterns.entrySet().stream()
                .filter(e -> e.getValue().stream().anyMatch(p -> p.matcher(text).find()))
                .map(Map.Entry::getKey)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static List<Pattern> patterns(Ticker ticker, List<String> names) {
        List<Pattern> list = new ArrayList<>();
        names.stream().filter(name -> !name.isBlank())
                .map(name -> Pattern.compile(BEFORE + words(name) + AFTER,
                        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE))
                .forEach(list::add);
        if (ticker.symbol().length() >= MIN_SYMBOL_LENGTH) {
            list.add(Pattern.compile(BEFORE + Pattern.quote(ticker.symbol()) + AFTER));
        }
        return List.copyOf(list);
    }

    private static String words(String name) {
        return Arrays.stream(name.strip().split("\\s+")).map(Pattern::quote).collect(Collectors.joining("\\s+"));
    }
}
