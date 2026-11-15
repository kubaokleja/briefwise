package com.briefwise.research.infrastructure.snapshot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.ChunkInput;
import com.briefwise.research.domain.model.ChunkVector;
import com.briefwise.research.domain.model.Chunker;
import com.briefwise.research.domain.model.ChunkingPolicy;
import com.briefwise.research.domain.model.EmbeddedDocument;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.port.ChunkRepository;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

/**
 * The vector snapshot (ADR 0029): written vectors load back bit for bit, the files are deterministic, and a load
 * refuses what does not match (another model or chunker, an unknown chunk, other text, edited bytes).
 */
class VectorSnapshotRoundTripTest {

    private static final String MODEL = "nomic-embed-text:v1.5";
    private static final int DIMS = 4;
    private static final Chunker CHUNKER = new Chunker(t -> t.split("\\s+").length, new ChunkingPolicy(512, 64, 100));
    private static final AccessionNo TEN_K = new AccessionNo("0000320193-26-000026");
    private static final AccessionNo EIGHT_K = new AccessionNo("0000320193-26-000024");
    private static final List<ChunkVector> ROWS = List.of(
            new ChunkVector(TEN_K, "1A", 0, "Supply chain risk.", vector(0.1f, -0.2f, 0.3f, 1e-7f)),
            new ChunkVector(TEN_K, "1A", 1, "Currency risk.", vector(0.5f, 0.5f, -0.5f, 0.5f)),
            new ChunkVector(EIGHT_K, "2.02", 0, "Revenue grew.", vector(1f, 0f, 0f, Float.MIN_VALUE)));

    private final JsonMapper json = JsonMapper.builder().build();

    @TempDir
    Path dir;

    @Test
    void written_vectors_load_back_exactly_and_the_files_are_deterministic() throws Exception {
        VectorSnapshotProperties properties = properties(MODEL);
        new FileVectorSnapshotWriter(properties, repository(ROWS), CHUNKER, json).write();

        Path modelDir = dir.resolve("nomic-embed-text_v1.5");   // ':' is not a file-name character everywhere
        assertThat(modelDir.resolve("vectors.f32")).hasSize(3L * DIMS * Float.BYTES);
        byte[] index = Files.readAllBytes(modelDir.resolve("index.json"));
        byte[] vectors = Files.readAllBytes(modelDir.resolve("vectors.f32"));
        assertThat(new String(index)).contains("\"chunkerVersion\" : \"chunks-1/512-64-100\"").doesNotContain("\r");

        EmbeddedDocument tenK = embedder(properties).embed(TEN_K, List.of(
                new ChunkInput("1A", 0, "header", "Supply chain risk."),
                new ChunkInput("1A", 1, "header", "Currency risk.")));
        assertThat(tenK.vectors()).containsExactly(ROWS.get(0).embedding(), ROWS.get(1).embedding());
        assertThat(tenK.tokens()).isZero();
        assertThat(tenK.batches()).isZero();

        new FileVectorSnapshotWriter(properties, repository(ROWS), CHUNKER, json).write();
        assertThat(Files.readAllBytes(modelDir.resolve("index.json"))).isEqualTo(index);
        assertThat(Files.readAllBytes(modelDir.resolve("vectors.f32"))).isEqualTo(vectors);
        assertThat(ByteBuffer.wrap(vectors).order(ByteOrder.LITTLE_ENDIAN).getFloat(0)).isEqualTo(0.1f);
    }

    @Test
    void a_chunk_the_snapshot_does_not_know_or_with_other_text_stops_the_run() {
        VectorSnapshotProperties properties = properties(MODEL);
        new FileVectorSnapshotWriter(properties, repository(ROWS), CHUNKER, json).write();
        SnapshotDocumentEmbedder embedder = embedder(properties);

        assertThatThrownBy(() -> embedder.embed(TEN_K, List.of(new ChunkInput("1A", 2, "h", "New text."))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("has no chunk");
        assertThatThrownBy(() -> embedder.embed(TEN_K, List.of(new ChunkInput("1A", 0, "h", "Edited text."))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("other text");
    }

    @Test
    void a_snapshot_of_another_model_or_chunker_is_refused() {
        new FileVectorSnapshotWriter(properties(MODEL), repository(ROWS), CHUNKER, json).write();
        Chunker otherChunker = new Chunker(t -> 1, new ChunkingPolicy(256, 32, 50));
        SnapshotDocumentEmbedder embedder = new SnapshotDocumentEmbedder(properties(MODEL), otherChunker, json);

        assertThatThrownBy(() -> embedder.embed(TEN_K, List.of(new ChunkInput("1A", 0, "h", "Supply chain risk."))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("was made with");
        assertThatThrownBy(() -> embedder(properties("other-model")).embed(TEN_K,
                List.of(new ChunkInput("1A", 0, "h", "Supply chain risk."))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("No vector snapshot");
    }

    @Test
    void edited_vector_bytes_are_refused() throws Exception {
        VectorSnapshotProperties properties = properties(MODEL);
        new FileVectorSnapshotWriter(properties, repository(ROWS), CHUNKER, json).write();
        Path vectors = dir.resolve("nomic-embed-text_v1.5").resolve("vectors.f32");
        byte[] bytes = Files.readAllBytes(vectors);
        bytes[5] ^= 1;
        Files.write(vectors, bytes);

        assertThatThrownBy(() -> embedder(properties).embed(TEN_K,
                List.of(new ChunkInput("1A", 0, "h", "Supply chain risk."))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("does not match its SHA-256");
    }

    @Test
    void nothing_stored_writes_nothing() {
        new FileVectorSnapshotWriter(properties(MODEL), repository(List.of()), CHUNKER, json).write();

        assertThat(dir.resolve("nomic-embed-text_v1.5")).doesNotExist();
    }

    private VectorSnapshotProperties properties(String model) {
        return new VectorSnapshotProperties("ollama", model, DIMS, "search_document: ", dir.toString());
    }

    private SnapshotDocumentEmbedder embedder(VectorSnapshotProperties properties) {
        return new SnapshotDocumentEmbedder(properties, CHUNKER, json);
    }

    private static ChunkRepository repository(List<ChunkVector> rows) {
        ChunkRepository repository = mock();
        when(repository.vectors("chunks-1/512-64-100", MODEL)).thenReturn(rows);
        return repository;
    }

    private static Embedding vector(float... values) {
        return new Embedding(values);
    }
}
