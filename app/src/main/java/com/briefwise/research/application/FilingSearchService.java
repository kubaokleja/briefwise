package com.briefwise.research.application;

import com.briefwise.research.domain.model.RewrittenQuery;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.model.VectorScan;
import com.briefwise.research.domain.port.FilingSearch;
import com.briefwise.research.domain.port.QueryEmbedder;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Filing search (ADR 0030, 0036, 0037): rewrite the query if enabled (filters the question implies, as of today),
 * embed it, then rank the chunks of the same model in the requested mode (vector, keyword or hybrid; the index for
 * the vector side). The query is embedded in every mode: keyword hits also show their cosine similarity, and query
 * and document vectors are only comparable within one model, so the model filter comes from the query embedder.
 */
@Service
class FilingSearchService implements FilingSearch {

    private static final Logger log = LoggerFactory.getLogger(FilingSearchService.class);

    private final QueryEmbedder embedder;
    private final ChunkRetriever retriever;
    private final Clock clock;

    FilingSearchService(QueryEmbedder embedder, ChunkRetriever retriever, Clock clock) {
        this.embedder = embedder;
        this.retriever = retriever;
        this.clock = clock;
    }

    @Override
    public SearchMode defaultMode() {
        return retriever.policy().defaultMode();
    }

    /** The hits, and the companies the search was about: the caller's tickers, or those the rewriter found. */
    record Found(List<SearchHit> hits, Set<Ticker> tickers) {
    }

    @Override
    public List<SearchHit> search(SearchQuery query, SearchMode mode) {
        return find(query, mode).hits();
    }

    /** Pre-check of the query embedding budget (ADR 0039); every search mode embeds the query. */
    void ensureAvailable() {
        embedder.ensureAvailable();
    }

    /** {@link #search}, plus the tickers: the research answer needs one company for its news and daily move. */
    Found find(SearchQuery query, SearchMode mode) {
        RewrittenQuery rewritten = retriever.policy().rewrite()
                ? retriever.rewrite(query, LocalDate.now(clock)) : RewrittenQuery.none(query);
        ChunkRetriever.Retrieval result = retriever.retrieve(rewritten, embedder.embed(query.text()),
                embedder.model(), mode, VectorScan.ANN);
        rewritten.describe().ifPresent(applied ->
                log.info("Query rewritten: {}{}", applied, result.fellBack() ? " (no hits; caller's filters used)" : ""));
        return new Found(result.hits(), rewritten.query().tickers());
    }
}
