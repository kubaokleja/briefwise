package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.ChunkVector;
import com.briefwise.research.domain.model.Filing;
import com.briefwise.research.domain.model.FilingChunk;
import java.util.List;
import java.util.UUID;

/** Outbound port: embedded chunks of stored filings ({@code research_chunks}, ADR 0030). */
public interface ChunkRepository {

    /** All chunks of the filing, and those of them made by this chunker version and embedding model. */
    ChunkCount count(UUID filingId, String chunkerVersion, String embeddingModel);

    /**
     * Replaces all chunks of the stored filing in one transaction. The filing's ticker, form and filing date are
     * copied to every chunk, so search filters need no join.
     */
    void replace(Filing filing, String chunkerVersion, String embeddingModel, List<FilingChunk> chunks);

    /** Every chunk of this chunker version and model, ordered by ticker, accession, section and chunk ordinal. */
    List<ChunkVector> vectors(String chunkerVersion, String embeddingModel);

    record ChunkCount(int all, int current) {

        /** At least one chunk, and every chunk is current. A filing without chunks is always re-chunked. */
        public boolean upToDate() {
            return all > 0 && all == current;
        }
    }
}
