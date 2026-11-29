package com.briefwise.research.domain.model;

/**
 * What a retrieval run is gated against (ADR 0035): the committed {@code baseline.json}, or a run in that shape. The
 * golden fingerprint decides comparability; model, chunker version and query provider are recorded and named in the
 * message when they differ, and so is the search {@code method} (ADR 0036; a baseline from before slice 5 is
 * {@code VECTOR}); {@code filteredRecallAt5} is the gated number, the others are context.
 */
public record RetrievalBaseline(String model, String chunkerVersion, String queryProvider, SearchMode method,
                                RagGoldenFingerprint golden,
                                double filteredRecallAt5, double unfilteredRecallAt5, double filteredMrrAt10) {
}
