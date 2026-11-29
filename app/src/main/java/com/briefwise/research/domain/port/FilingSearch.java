package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchQuery;
import java.util.List;

/**
 * Inbound port: vector search over the filing chunks (slice 4 baseline; hybrid in slice 5). Embeds the query with
 * the configured query embedder and searches the chunks of the same model. Implemented by a package-private service.
 */
public interface FilingSearch {

    /**
     * @throws com.briefwise.shared.domain.exception.ReplayMissException in replay mode, for an unrecorded query
     * @throws com.briefwise.shared.domain.exception.UsageLimitExceededException if the query budget is used up
     */
    List<SearchHit> search(SearchQuery query, SearchMode mode);
}
