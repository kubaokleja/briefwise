package com.briefwise.research.application;

import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.model.VectorScan;
import com.briefwise.research.domain.port.FilingSearch;
import com.briefwise.research.domain.port.QueryEmbedder;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Filing search (ADR 0030, 0036): embed the query, then rank the chunks of the same model in the requested mode
 * (vector, keyword or hybrid; the index for the vector side). The query is embedded in every mode: keyword hits also
 * show their cosine similarity, and query and document vectors are only comparable within one model, so the model
 * filter comes from the query embedder.
 */
@Service
class FilingSearchService implements FilingSearch {

    private final QueryEmbedder embedder;
    private final ChunkRetriever retriever;

    FilingSearchService(QueryEmbedder embedder, ChunkRetriever retriever) {
        this.embedder = embedder;
        this.retriever = retriever;
    }

    @Override
    public SearchMode defaultMode() {
        return retriever.policy().defaultMode();
    }

    @Override
    public List<SearchHit> search(SearchQuery query, SearchMode mode) {
        return retriever.retrieve(query, embedder.embed(query.text()), embedder.model(), mode, VectorScan.ANN);
    }
}
