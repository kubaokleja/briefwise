package com.briefwise.research.domain.model;

import java.util.List;

/**
 * One claim as the model wrote it, before validation: a sentence, the ids of the sources it relies on and a short
 * verbatim quote from one of them (ADR 0038, A3). Nothing in it is trusted yet; null fields become empty.
 */
public record ClaimDraft(String text, List<String> sourceIds, String quote) {

    public ClaimDraft {
        text = text == null ? "" : text.strip();
        sourceIds = sourceIds == null ? List.of() : sourceIds.stream().filter(id -> id != null).map(String::strip)
                .distinct().toList();
        quote = quote == null ? "" : quote.strip();
    }
}
