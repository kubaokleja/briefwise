package com.briefwise.research.application;

import com.briefwise.research.domain.model.QueryEmbeddingKey;
import com.briefwise.research.domain.model.QueryRecordingSummary;
import com.briefwise.research.domain.model.RagGoldenCase;
import com.briefwise.research.domain.model.RecordedQueryEmbedding;
import com.briefwise.research.domain.port.QueryEmbedder;
import com.briefwise.research.domain.port.QueryEmbeddingFixtures;
import com.briefwise.research.domain.port.QueryRecording;
import com.briefwise.research.domain.port.RagGoldenSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Records the golden-set query embeddings (ADR 0029). Only missing questions go to the model: Ollama vectors are not
 * bit-stable across versions and CPUs, so re-embedding a recorded question could move the eval without a code change.
 * The file follows golden-set order (stable diffs); two cases with the same question share one line.
 */
@Service
class QueryRecordingService implements QueryRecording {

    private static final Logger log = LoggerFactory.getLogger(QueryRecordingService.class);

    private final RagGoldenSet golden;
    private final QueryEmbedder embedder;
    private final QueryEmbeddingFixtures fixtures;

    QueryRecordingService(RagGoldenSet golden, QueryEmbedder embedder, QueryEmbeddingFixtures fixtures) {
        this.golden = golden;
        this.embedder = embedder;
        this.fixtures = fixtures;
    }

    @Override
    public QueryRecordingSummary recordGoldenQueries() {
        if (!embedder.live()) {
            throw new IllegalStateException("Recording needs the live model: set "
                    + "briefwise.research.embedding.provider=ollama (now a replay or test embedder)");
        }
        String model = embedder.model();
        String prefix = embedder.prefix();
        List<RagGoldenCase> cases = golden.load();
        Map<QueryEmbeddingKey, RecordedQueryEmbedding> existing = fixtures.read(model);
        Map<QueryEmbeddingKey, RecordedQueryEmbedding> recorded = new LinkedHashMap<>();
        int embedded = 0;
        for (RagGoldenCase c : cases) {
            QueryEmbeddingKey key = QueryEmbeddingKey.of(model, prefix, c.question());
            if (recorded.containsKey(key)) {
                continue;
            }
            RecordedQueryEmbedding entry = existing.get(key);
            if (entry == null) {
                entry = new RecordedQueryEmbedding(key, model, prefix, c.question(), embedder.embed(c.question()));
                embedded++;
            }
            recorded.put(key, entry);
        }
        int kept = recorded.size() - embedded;
        int dropped = (int) existing.keySet().stream().filter(k -> !recorded.containsKey(k)).count();
        fixtures.write(model, new ArrayList<>(recorded.values()));
        log.info("Recorded query embeddings of {} golden questions for {}: {} embedded, {} kept, {} dropped",
                cases.size(), model, embedded, kept, dropped);
        return new QueryRecordingSummary(model, prefix, cases.size(), embedded, kept, dropped);
    }
}
