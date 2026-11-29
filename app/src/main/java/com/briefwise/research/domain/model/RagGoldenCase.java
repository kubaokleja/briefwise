package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.util.List;
import java.util.Set;

/**
 * One case of the RAG golden set (ADR 0034): a question in RM phrasing, the tickers it is about (the filter of the
 * filtered eval mode; empty for a company outside the corpus) and the passages that answer it. Unanswerable cases
 * have no anchors; the others have 1 to 3, any of which counts as relevant.
 */
public record RagGoldenCase(String id, String question, Kind kind, Set<Ticker> tickers, List<Anchor> anchors) {

    public enum Kind { ANSWERABLE, MULTI_TICKER, UNANSWERABLE }

    /** A passage that answers the question: a verbatim span of one filing section (stable across re-chunking). */
    public record Anchor(AccessionNo accessionNo, String itemId, String span) {

        public Anchor {
            if (accessionNo == null || itemId == null || itemId.isBlank() || span == null || span.isBlank()) {
                throw new IllegalArgumentException("an anchor needs an accession, an item and a span");
            }
        }
    }

    public RagGoldenCase {
        if (id == null || id.isBlank() || question == null || question.isBlank() || kind == null) {
            throw new IllegalArgumentException("a golden case needs an id, a question and a kind");
        }
        tickers = Set.copyOf(tickers);
        anchors = List.copyOf(anchors);
        if ((kind == Kind.UNANSWERABLE) != anchors.isEmpty()) {
            throw new IllegalArgumentException("case " + id + ": only unanswerable cases have no anchors");
        }
    }

    public boolean answerable() {
        return kind != Kind.UNANSWERABLE;
    }
}
