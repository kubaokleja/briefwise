package com.briefwise.research.infrastructure.snapshot;

import java.nio.file.Path;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where document vectors come from (ADR 0029): {@code source} is {@code snapshot} (read {@code snapshot-dir}),
 * {@code ollama} (live, and the snapshot is written after each ingest run) or, in tests only, a fake. The model,
 * dimensions and document prefix are the same keys the Ollama adapter reads; a snapshot made with others is refused.
 * The directory is relative to {@code app/}, bound as a {@code String} like the filing snapshot.
 */
@ConfigurationProperties("briefwise.research.embedding")
record VectorSnapshotProperties(@DefaultValue("snapshot") String source,
                                String model,
                                @DefaultValue("768") int dimensions,
                                @DefaultValue("") String documentPrefix,
                                @DefaultValue("../data/embeddings") String snapshotDir) {

    private static final Pattern UNSAFE = Pattern.compile("[^A-Za-z0-9._-]");

    /** {@code {snapshot-dir}/{model}/}; characters a file name cannot hold everywhere ({@code :}) become {@code _}. */
    Path modelDir() {
        return Path.of(snapshotDir).resolve(UNSAFE.matcher(model).replaceAll("_"));
    }
}
