package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.util.Objects;

/**
 * One filing after ingest: what was done, how many of its sections the injection screen flagged, and its chunks
 * (suspected sections have none).
 */
public record IngestedFiling(Ticker ticker, FilingRef ref, IngestOutcome outcome, int sections,
                             int suspectedSections, ChunkingOutcome chunking) {

    public IngestedFiling {
        Objects.requireNonNull(ticker, "ticker");
        Objects.requireNonNull(ref, "ref");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(chunking, "chunking");
        if (sections < 0 || suspectedSections < 0 || suspectedSections > sections) {
            throw new IllegalArgumentException("Invalid section counts " + suspectedSections + " of " + sections);
        }
    }
}
