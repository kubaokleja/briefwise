package com.briefwise.research.domain.port;

/**
 * Outbound port: after a live-embedding ingest, writes the stored vectors to the committed snapshot (ADR 0029), so a
 * re-embed shows up as a git diff and Neon, the demo and the CI eval load the same vectors without a model. A no-op
 * when vectors come from the snapshot or a test fake.
 */
public interface VectorSnapshotWriter {

    void write();
}
