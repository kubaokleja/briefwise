package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One retrieved chunk: where it comes from (filing, section, position), its text and its cosine similarity to the
 * query ({@code 1 - cosine distance}, at most 1). {@code rank} starts at 1.
 */
public record SearchHit(UUID chunkId, Ticker ticker, AccessionNo accessionNo, FilingType form, LocalDate filedAt,
                        String itemId, String sectionTitle, int ordinal, String text, double similarity, int rank) {

    public SearchHit {
        if (rank < 1) {
            throw new IllegalArgumentException("rank starts at 1: " + rank);
        }
    }
}
