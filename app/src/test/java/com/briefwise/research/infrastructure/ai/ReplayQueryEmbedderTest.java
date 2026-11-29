package com.briefwise.research.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.RecordedQueryEmbedding;
import com.briefwise.shared.domain.exception.ReplayMissException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Query replay (ADR 0029): the JSONL fixtures round-trip bit for bit, a recorded query is found again after
 * whitespace changes, a miss throws, and a duplicate, malformed, edited or wrong-dimension line fails startup.
 */
class ReplayQueryEmbedderTest {

    private static final String MODEL = "nomic-embed-text:v1.5";
    private static final String PREFIX = "search_query: ";
    private static final int DIMS = 4;

    @TempDir
    Path dir;

    @Test
    void recordings_round_trip_exactly_and_replay_by_normalised_query() {
        Embedding vector = new Embedding(new float[] {0.1f, -0.333333343f, 1e-7f, 0.70710677f});
        fixtures().write(MODEL, List.of(RecordedQueryEmbedding.of(MODEL, PREFIX, "Why is JPM down?", vector)));

        assertThat(dir.resolve("nomic-embed-text_v1.5.jsonl")).exists();
        ReplayQueryEmbedder replay = new ReplayQueryEmbedder(properties(), fixtures());

        assertThat(replay.embed(" Why is  JPM\ndown? ")).isEqualTo(vector);
        assertThat(replay.live()).isFalse();
        assertThat(replay.prefix()).isEqualTo(PREFIX);
    }

    @Test
    void an_unrecorded_query_is_a_miss() {
        fixtures().write(MODEL, List.of());
        ReplayQueryEmbedder replay = new ReplayQueryEmbedder(properties(), fixtures());

        assertThatThrownBy(() -> replay.embed("why is jpm down?"))   // case is part of the key
                .isInstanceOf(ReplayMissException.class)
                .hasMessageContaining("research-query");
    }

    @Test
    void no_file_means_no_recordings() {
        assertThat(fixtures().read(MODEL)).isEmpty();
    }

    @Test
    void a_duplicate_line_fails_startup() throws IOException {
        fixtures().write(MODEL, List.of(entry("q")));
        String line = Files.readString(file());
        Files.writeString(file(), line + line, StandardCharsets.UTF_8);

        assertThatThrownBy(() -> new ReplayQueryEmbedder(properties(), fixtures()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("duplicate key");
    }

    @Test
    void a_malformed_line_fails_startup() throws IOException {
        Files.writeString(file(), "{not json\n", StandardCharsets.UTF_8);

        assertThatThrownBy(() -> fixtures().read(MODEL))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("line 1: malformed");
    }

    @Test
    void an_edited_query_no_longer_matches_its_key() throws IOException {
        fixtures().write(MODEL, List.of(entry("Why is JPM down?")));
        Files.writeString(file(), Files.readString(file()).replace("JPM", "KO"), StandardCharsets.UTF_8);

        assertThatThrownBy(() -> fixtures().read(MODEL))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("key does not match");
    }

    @Test
    void a_vector_of_another_dimension_fails_startup() {
        fixtures().write(MODEL, List.of(RecordedQueryEmbedding.of(MODEL, PREFIX, "q", new Embedding(new float[] {1f}))));

        assertThatThrownBy(() -> fixtures().read(MODEL))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("1 dimensions, expected 4");
    }

    private RecordedQueryEmbedding entry(String query) {
        return RecordedQueryEmbedding.of(MODEL, PREFIX, query, new Embedding(new float[] {0.5f, 0.5f, 0.5f, 0.5f}));
    }

    private Path file() {
        return dir.resolve("nomic-embed-text_v1.5.jsonl");
    }

    private QueryEmbeddingProperties properties() {
        return new QueryEmbeddingProperties(MODEL, DIMS, PREFIX, "replay", "research-query", dir.toString());
    }

    private JsonlQueryEmbeddingFixtures fixtures() {
        return new JsonlQueryEmbeddingFixtures(properties());
    }
}
