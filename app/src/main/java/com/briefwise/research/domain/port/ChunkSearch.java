package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchQuery;
import java.util.List;

/** Outbound port: nearest-neighbour search over the stored chunk vectors (ADR 0030). */
public interface ChunkSearch {

    /**
     * The {@code query.topK()} chunks of {@code model} closest to {@code vector} by cosine distance that pass the
     * query's filters, closest first; equal distances in chunk-id order. Fewer hits if fewer chunks pass.
     */
    List<SearchHit> search(SearchQuery query, Embedding vector, String model, SearchMode mode);
}
