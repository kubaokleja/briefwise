package com.briefwise.research.infrastructure.snapshot;

import com.briefwise.research.domain.model.ChunkVector;
import com.briefwise.research.domain.model.Chunker;
import com.briefwise.research.domain.port.ChunkRepository;
import com.briefwise.research.domain.port.VectorSnapshotWriter;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * After a live-embedding ingest ({@code source=ollama}), writes every stored chunk of the configured model and
 * chunker version to {@code data/embeddings/{model}/} (ADR 0029). The snapshot is the whole database's current
 * vectors, in a fixed order, so it is the same however the filings were ingested.
 */
@Component
@ConditionalOnProperty(prefix = "briefwise.research.embedding", name = "source", havingValue = "ollama")
class FileVectorSnapshotWriter implements VectorSnapshotWriter {

    private static final Logger log = LoggerFactory.getLogger(FileVectorSnapshotWriter.class);

    private final VectorSnapshotProperties properties;
    private final ChunkRepository chunks;
    private final VectorSnapshot.Header header;
    private final JsonMapper json;

    FileVectorSnapshotWriter(VectorSnapshotProperties properties, ChunkRepository chunks, Chunker chunker,
                             JsonMapper json) {
        this.properties = properties;
        this.chunks = chunks;
        this.header = new VectorSnapshot.Header(properties.model(), properties.dimensions(),
                properties.documentPrefix(), chunker.version());
        this.json = json;
    }

    @Override
    public void write() {
        List<ChunkVector> rows = chunks.vectors(header.chunkerVersion(), header.model());
        if (rows.isEmpty()) {
            log.info("No chunks of {} ({}) stored: vector snapshot not written", header.model(),
                    header.chunkerVersion());
            return;
        }
        VectorSnapshot.write(properties.modelDir(), header, rows, json);
        log.info("Vector snapshot {} written: {} chunks", properties.modelDir(), rows.size());
    }
}
