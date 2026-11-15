package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.time.Duration;
import java.util.List;

/**
 * One ingest run: the companies asked for, those without EDGAR filings (funds, no CIK), how many filings the
 * selection policy picked, what happened to each, and what failed; plus the chunk and embedding totals (ADR 0028).
 */
public record FilingIngestSummary(List<Ticker> companies, List<Ticker> skipped, int selected,
                                  List<IngestedFiling> ingested, List<FailedFiling> failed) {

    public FilingIngestSummary {
        companies = List.copyOf(companies);
        skipped = List.copyOf(skipped);
        ingested = List.copyOf(ingested);
        failed = List.copyOf(failed);
    }

    public long count(IngestOutcome outcome) {
        return ingested.stream().filter(f -> f.outcome() == outcome).count();
    }

    public int sections() {
        return ingested.stream().mapToInt(IngestedFiling::sections).sum();
    }

    public int suspectedSections() {
        return ingested.stream().mapToInt(IngestedFiling::suspectedSections).sum();
    }

    public int chunks() {
        return ingested.stream().mapToInt(f -> f.chunking().chunks()).sum();
    }

    /** Filings whose chunks were rebuilt (and embedded) in this run. */
    public int rechunkedFilings() {
        return (int) ingested.stream().filter(f -> f.chunking().rebuilt()).count();
    }

    public int embeddedTokens() {
        return ingested.stream().mapToInt(f -> f.chunking().embeddedTokens()).sum();
    }

    public int embeddingBatches() {
        return ingested.stream().mapToInt(f -> f.chunking().embeddingBatches()).sum();
    }

    public Duration embeddingLatency() {
        return ingested.stream().map(f -> f.chunking().embeddingLatency()).reduce(Duration.ZERO, Duration::plus);
    }
}
