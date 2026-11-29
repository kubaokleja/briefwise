package com.briefwise.research.application;

import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.HybridRanker;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchPolicy;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.model.VectorScan;
import com.briefwise.research.domain.port.ChunkSearch;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * One search mode over an already embedded query (ADR 0036), shared by the search and the retrieval eval, so the
 * eval measures exactly what users get. Hybrid: {@code candidates} from each side (same filters), then reciprocal
 * rank fusion down to {@code topK}.
 */
@Component
class ChunkRetriever {

    private final ChunkSearch chunks;
    private final SearchPolicy policy;

    ChunkRetriever(ChunkSearch chunks, SearchPolicy policy) {
        this.chunks = chunks;
        this.policy = policy;
    }

    SearchPolicy policy() {
        return policy;
    }

    List<SearchHit> retrieve(SearchQuery query, Embedding vector, String model, SearchMode mode, VectorScan scan) {
        return switch (mode) {
            case VECTOR -> chunks.nearest(query, vector, model, scan, query.topK());
            case KEYWORD -> chunks.keyword(query, vector, model, query.topK());
            case HYBRID -> HybridRanker.fuse(chunks.nearest(query, vector, model, scan, policy.candidates()),
                    chunks.keyword(query, vector, model, policy.candidates()), policy.rrfK(), query.topK());
        };
    }
}
