package com.briefwise.research.application;

import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.HybridRanker;
import com.briefwise.research.domain.model.QueryRewriter;
import com.briefwise.research.domain.model.RewrittenQuery;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchPolicy;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.model.VectorScan;
import com.briefwise.research.domain.port.ChunkSearch;
import com.briefwise.research.domain.port.FiscalCalendars;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * One search mode over an already embedded query (ADR 0036), shared by the search and the retrieval eval, so the
 * eval measures exactly what users get. Hybrid: {@code candidates} from each side (same filters), then reciprocal
 * rank fusion down to {@code topK}.
 * <p>
 * Query rewriting (ADR 0037) only adds filters, so the same query vector serves both queries. If the narrowed query
 * finds nothing (a quarter not reported yet, an alias of a company without filings), the caller's query runs instead.
 */
@Component
class ChunkRetriever {

    /** Hits and whether the narrowed query found nothing, so the caller's query ran. */
    record Retrieval(List<SearchHit> hits, boolean fellBack) {
    }

    private final ChunkSearch chunks;
    private final SearchPolicy policy;
    private final QueryRewriter rewriter;
    private final FiscalCalendars calendars;

    ChunkRetriever(ChunkSearch chunks, SearchPolicy policy, QueryRewriter rewriter, FiscalCalendars calendars) {
        this.chunks = chunks;
        this.policy = policy;
        this.rewriter = rewriter;
        this.calendars = calendars;
    }

    SearchPolicy policy() {
        return policy;
    }

    /** The rewritten query as of {@code asOf}. */
    RewrittenQuery rewrite(SearchQuery query, LocalDate asOf) {
        return rewriter.rewrite(query, asOf, calendars::of);
    }

    Retrieval retrieve(RewrittenQuery query, Embedding vector, String model, SearchMode mode, VectorScan scan) {
        List<SearchHit> hits = retrieve(query.query(), vector, model, mode, scan);
        if (hits.isEmpty() && query.changed()) {
            return new Retrieval(retrieve(query.original(), vector, model, mode, scan), true);
        }
        return new Retrieval(hits, false);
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
