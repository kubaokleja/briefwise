package com.briefwise.research.infrastructure.ai;

import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.QueryEmbeddingKey;
import com.briefwise.research.domain.model.RecordedQueryEmbedding;
import com.briefwise.research.domain.port.QueryEmbeddingFixtures;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Query recordings as JSON lines (ADR 0029), one file per model: {@code {query-replay-dir}/{model}.jsonl}, one line
 * per query with {@code key}, {@code model}, {@code prefix}, {@code query}, {@code dimensions} and {@code vector}.
 * Floats are written in their shortest exact form, so a vector reads back bit for bit. Lives in its own directory
 * under {@code evals/replay/}, which the chat replay store does not descend into.
 */
@Component
class JsonlQueryEmbeddingFixtures implements QueryEmbeddingFixtures {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final QueryEmbeddingProperties properties;

    JsonlQueryEmbeddingFixtures(QueryEmbeddingProperties properties) {
        this.properties = properties;
    }

    @Override
    public Map<QueryEmbeddingKey, RecordedQueryEmbedding> read(String model) {
        Path file = properties.fixtureFile(model);
        Map<QueryEmbeddingKey, RecordedQueryEmbedding> entries = new LinkedHashMap<>();
        if (!Files.exists(file)) {
            return entries;
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) {
                continue;
            }
            RecordedQueryEmbedding entry = parse(file, i + 1, lines.get(i), model);
            if (entries.putIfAbsent(entry.key(), entry) != null) {
                throw new IllegalStateException(file + " line " + (i + 1) + ": duplicate key " + entry.key());
            }
        }
        return entries;
    }

    private RecordedQueryEmbedding parse(Path file, int lineNo, String text, String model) {
        Line line;
        try {
            line = JSON.readValue(text, Line.class);
        } catch (JacksonException e) {
            throw new IllegalStateException(file + " line " + lineNo + ": malformed (" + e.getOriginalMessage() + ")", e);
        }
        String where = file + " line " + lineNo + ": ";
        if (line.key() == null || line.query() == null || line.prefix() == null || line.vector() == null) {
            throw new IllegalStateException(where + "key, prefix, query and vector are required");
        }
        if (!model.equals(line.model())) {
            throw new IllegalStateException(where + "model " + line.model() + ", expected " + model);
        }
        if (line.vector().length != properties.dimensions() || line.dimensions() != properties.dimensions()) {
            throw new IllegalStateException(where + line.vector().length + " dimensions, expected "
                    + properties.dimensions());
        }
        try {
            return new RecordedQueryEmbedding(new QueryEmbeddingKey(line.key()), line.model(), line.prefix(),
                    line.query(), new Embedding(line.vector()));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(where + e.getMessage(), e);
        }
    }

    @Override
    public void write(String model, List<RecordedQueryEmbedding> recordings) {
        Path file = properties.fixtureFile(model);
        StringBuilder out = new StringBuilder();
        for (RecordedQueryEmbedding r : recordings) {
            float[] vector = r.vector().values();
            out.append(JSON.writeValueAsString(
                    new Line(r.key().hash(), r.model(), r.prefix(), r.query(), vector.length, vector))).append('\n');
        }
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, out, StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write " + file, e);
        }
    }

    record Line(String key, String model, String prefix, String query, int dimensions, float[] vector) {
    }
}
