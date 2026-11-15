package com.briefwise.research.infrastructure.snapshot;

import com.briefwise.research.domain.port.VectorSnapshotWriter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/** Vectors that came from the snapshot (or a test fake) are not written back. */
@Component
@ConditionalOnExpression("'${briefwise.research.embedding.source:snapshot}' != 'ollama'")
class NoOpVectorSnapshotWriter implements VectorSnapshotWriter {

    @Override
    public void write() {
        // nothing to write
    }
}
