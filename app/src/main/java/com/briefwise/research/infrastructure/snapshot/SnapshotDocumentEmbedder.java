package com.briefwise.research.infrastructure.snapshot;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.ChunkInput;
import com.briefwise.research.domain.model.Chunker;
import com.briefwise.research.domain.model.EmbeddedDocument;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.port.DocumentEmbedder;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Document vectors from the committed snapshot (ADR 0029): Neon, the demo, the CI eval and the default, no model. The
 * snapshot is read on first use, so the app starts without one. Each chunk is found by accession, item and ordinal
 * and must have the same text hash: a chunk the snapshot does not know (a new filing, an edited filing, another
 * chunker) stops the run instead of getting a vector of other text.
 */
@Component
@ConditionalOnProperty(prefix = "briefwise.research.embedding", name = "source", havingValue = "snapshot",
        matchIfMissing = true)
class SnapshotDocumentEmbedder implements DocumentEmbedder {

    private static final Logger log = LoggerFactory.getLogger(SnapshotDocumentEmbedder.class);

    private final VectorSnapshotProperties properties;
    private final VectorSnapshot.Header header;
    private final JsonMapper json;
    private volatile VectorSnapshot.Loaded loaded;

    SnapshotDocumentEmbedder(VectorSnapshotProperties properties, Chunker chunker, JsonMapper json) {
        this.properties = properties;
        this.header = new VectorSnapshot.Header(properties.model(), properties.dimensions(),
                properties.documentPrefix(), chunker.version());
        this.json = json;
    }

    @Override
    public String model() {
        return properties.model();
    }

    @Override
    public EmbeddedDocument embed(AccessionNo accessionNo, List<ChunkInput> chunks) {
        VectorSnapshot.Loaded snapshot = snapshot();
        List<Embedding> vectors = new ArrayList<>(chunks.size());
        for (ChunkInput chunk : chunks) {
            String where = accessionNo.value() + " " + chunk.itemId() + "#" + chunk.ordinal();
            VectorSnapshot.Entry entry = snapshot.entries()
                    .get(VectorSnapshot.key(accessionNo.value(), chunk.itemId(), chunk.ordinal()));
            if (entry == null) {
                throw new IllegalStateException("The vector snapshot has no chunk " + where
                        + ": re-embed with briefwise.research.embedding.source=ollama");
            }
            if (!entry.textSha256().equals(VectorSnapshot.sha256(chunk.text()))) {
                throw new IllegalStateException("The vector snapshot holds other text for chunk " + where
                        + ": the filing or the chunker changed, re-embed");
            }
            vectors.add(snapshot.vector(entry.row()));
        }
        return new EmbeddedDocument(vectors, 0, 0, Duration.ZERO);
    }

    private VectorSnapshot.Loaded snapshot() {
        VectorSnapshot.Loaded current = loaded;
        if (current == null) {
            synchronized (this) {
                current = loaded;
                if (current == null) {
                    current = VectorSnapshot.read(properties.modelDir(), header, json);
                    log.info("Vector snapshot {} loaded: {} chunks of {} ({})", properties.modelDir(),
                            current.entries().size(), header.model(), header.chunkerVersion());
                    loaded = current;
                }
            }
        }
        return current;
    }
}
