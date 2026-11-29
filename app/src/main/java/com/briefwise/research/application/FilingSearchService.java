package com.briefwise.research.application;

import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.port.ChunkSearch;
import com.briefwise.research.domain.port.FilingSearch;
import com.briefwise.research.domain.port.QueryEmbedder;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Vector search (ADR 0030): embed the query, then nearest neighbours among the chunks of the same model. Query and
 * document vectors are only comparable within one model, so the model filter comes from the query embedder.
 */
@Service
class FilingSearchService implements FilingSearch {

    private final QueryEmbedder embedder;
    private final ChunkSearch chunks;

    FilingSearchService(QueryEmbedder embedder, ChunkSearch chunks) {
        this.embedder = embedder;
        this.chunks = chunks;
    }

    @Override
    public List<SearchHit> search(SearchQuery query, SearchMode mode) {
        return chunks.search(query, embedder.embed(query.text()), embedder.model(), mode);
    }
}
