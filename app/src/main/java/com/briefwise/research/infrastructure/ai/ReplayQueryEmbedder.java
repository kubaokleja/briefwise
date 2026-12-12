package com.briefwise.research.infrastructure.ai;

import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.QueryEmbeddingKey;
import com.briefwise.research.domain.model.RecordedQueryEmbedding;
import com.briefwise.research.domain.port.QueryEmbedder;
import com.briefwise.research.domain.port.QueryEmbeddingFixtures;
import com.briefwise.shared.domain.exception.ReplayMissException;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Recorded query embeddings (ADR 0029), active with {@code briefwise.research.embedding.provider=replay}: the
 * retrieval eval in CI, the {@code eval} profile and the demo, with no model. The fixtures of the configured model
 * are loaded at startup, so a malformed or duplicate line fails startup. An unrecorded query throws
 * {@link ReplayMissException}; there is no fallback, because a made-up vector would return made-up passages.
 * <p>
 * A replayed vector costs nothing and calls nothing, so it passes no budget gate and writes no generation-log row
 * (the direction of the 2026-11-07 Domain Questions Log entry: budget for live calls only).
 */
@Component
@ConditionalOnProperty(prefix = "briefwise.research.embedding", name = "provider", havingValue = "replay")
class ReplayQueryEmbedder implements QueryEmbedder {

    private static final Logger log = LoggerFactory.getLogger(ReplayQueryEmbedder.class);

    private final QueryEmbeddingProperties properties;
    private final Map<QueryEmbeddingKey, RecordedQueryEmbedding> recordings;

    ReplayQueryEmbedder(QueryEmbeddingProperties properties, QueryEmbeddingFixtures fixtures) {
        this.properties = properties;
        this.recordings = Map.copyOf(fixtures.read(properties.model()));
        log.info("Query embedding replay: {} recorded queries of {} from {}", recordings.size(), properties.model(),
                properties.fixtureFile(properties.model()));
    }

    @Override
    public String model() {
        return properties.model();
    }

    @Override
    public String prefix() {
        return properties.queryPrefix();
    }

    @Override
    public boolean live() {
        return false;
    }

    @Override
    public Embedding embed(String query) {
        if (QueryEmbeddingKey.normalize(query).isEmpty()) {
            throw new IllegalArgumentException("query must not be blank");
        }
        QueryEmbeddingKey key = QueryEmbeddingKey.of(properties.model(), properties.queryPrefix(), query);
        RecordedQueryEmbedding recorded = recordings.get(key);
        if (recorded == null) {
            throw new ReplayMissException(properties.queryFeature(), key.hash());
        }
        return recorded.vector();
    }

    /** Replay calls no model, so there is no budget to check. */
    @Override
    public void ensureAvailable() {
    }
}
