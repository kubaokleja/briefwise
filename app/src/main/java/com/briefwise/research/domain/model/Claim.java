package com.briefwise.research.domain.model;

import java.util.List;
import java.util.Objects;

/**
 * A claim that passed {@link AnswerValidator}: every cited id was supplied, the quote is in one of the cited sources
 * and every number in the text appears in them.
 */
public record Claim(String text, List<String> sourceIds, String quote) {

    public Claim {
        Objects.requireNonNull(text, "text");
        sourceIds = List.copyOf(sourceIds);
        Objects.requireNonNull(quote, "quote");
        if (text.isBlank() || sourceIds.isEmpty() || quote.isBlank()) {
            throw new IllegalArgumentException("A claim has text, at least one source and a quote");
        }
    }
}
