package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.model.VectorScan;
import java.util.List;

/**
 * Outbound port: the two candidate lists of filing search (ADR 0030, 0036). Both apply the query's filters and the
 * model filter, return at most {@code limit} hits ranked from 1 and carry the cosine similarity to {@code vector}.
 * The query's own {@code topK} is ignored: the caller picks the limit (a hybrid search takes more candidates).
 */
public interface ChunkSearch {

    /** Closest to {@code vector} by cosine distance first; equal distances in chunk-id order. */
    List<SearchHit> nearest(SearchQuery query, Embedding vector, String model, VectorScan scan, int limit);

    /**
     * Chunks containing at least one word of the query text (stemmed, stopwords dropped), the best full-text rank
     * first; equal ranks in chunk-id order. Empty if the text has no searchable word.
     */
    List<SearchHit> keyword(SearchQuery query, Embedding vector, String model, int limit);
}
