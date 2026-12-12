package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * One retrieved chunk: where it comes from (filing, section, position), its text and its cosine similarity to the
 * query ({@code 1 - cosine distance}, at most 1). {@code rank} starts at 1. {@code sourceUrl}: the filing document on
 * EDGAR, for the RM's citation link (not sent to the model).
 */
public record SearchHit(UUID chunkId, Ticker ticker, AccessionNo accessionNo, FilingType form, LocalDate filedAt,
                        String itemId, String sectionTitle, int ordinal, String text, double similarity, int rank,
                        Optional<String> sourceUrl) {

    public SearchHit {
        Objects.requireNonNull(sourceUrl, "sourceUrl");
        if (rank < 1) {
            throw new IllegalArgumentException("rank starts at 1: " + rank);
        }
    }

    /** A hit without a document link (tests, fixtures). */
    public SearchHit(UUID chunkId, Ticker ticker, AccessionNo accessionNo, FilingType form, LocalDate filedAt,
                     String itemId, String sectionTitle, int ordinal, String text, double similarity, int rank) {
        this(chunkId, ticker, accessionNo, form, filedAt, itemId, sectionTitle, ordinal, text, similarity, rank,
                Optional.empty());
    }
}
