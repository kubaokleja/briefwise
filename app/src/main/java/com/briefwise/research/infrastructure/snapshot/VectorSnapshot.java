package com.briefwise.research.infrastructure.snapshot;

import com.briefwise.research.domain.model.ChunkVector;
import com.briefwise.research.domain.model.Embedding;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import tools.jackson.core.util.DefaultIndenter;
import tools.jackson.core.util.DefaultPrettyPrinter;
import tools.jackson.databind.ObjectWriter;
import tools.jackson.databind.json.JsonMapper;

/**
 * The committed vector snapshot of one model (ADR 0029), in {@code {dir}/}:
 * <ul>
 *   <li>{@code vectors.f32}: the vectors as little-endian float32, row after row, no header;</li>
 *   <li>{@code index.json}: format version, model, dimensions, document prefix, chunker version, the SHA-256 of
 *       {@code vectors.f32}, and per row the chunk's accession, item id, ordinal and the SHA-256 of its text.</li>
 * </ul>
 * Chunk text is not stored again: a load re-chunks the filing snapshot and matches each chunk by position, then by
 * text hash. Output is deterministic (rows in the order given, LF line endings), so an unchanged re-embed changes no
 * byte in git.
 */
final class VectorSnapshot {

    static final int FORMAT_VERSION = 1;
    static final String VECTORS = "vectors.f32";
    static final String INDEX = "index.json";

    private VectorSnapshot() {
    }

    /** What a snapshot was made with; a load refuses one made with anything else. */
    record Header(String model, int dimensions, String documentPrefix, String chunkerVersion) {

        Header {
            Objects.requireNonNull(model, "model");
            Objects.requireNonNull(documentPrefix, "documentPrefix");
            Objects.requireNonNull(chunkerVersion, "chunkerVersion");
        }
    }

    record Row(String accessionNo, String itemId, int ordinal, String textSha256) {}

    record Index(int formatVersion, String model, int dimensions, String documentPrefix, String chunkerVersion,
                 String vectorsSha256, List<Row> rows) {}

    /** The row position of each chunk and its text hash, keyed by {@link #key}. */
    record Loaded(Header header, Map<String, Entry> entries, float[] vectors) {

        Embedding vector(int row) {
            int dims = header.dimensions();
            float[] values = new float[dims];
            System.arraycopy(vectors, row * dims, values, 0, dims);
            return new Embedding(values);
        }
    }

    record Entry(int row, String textSha256) {}

    static String key(String accessionNo, String itemId, int ordinal) {
        return accessionNo + "\u001f" + itemId + "\u001f" + ordinal;
    }

    static String sha256(String text) {
        return sha256(text.getBytes(StandardCharsets.UTF_8));
    }

    static void write(Path dir, Header header, List<ChunkVector> rows, JsonMapper json) {
        ByteBuffer buffer = ByteBuffer.allocate(rows.size() * header.dimensions() * Float.BYTES)
                .order(ByteOrder.LITTLE_ENDIAN);
        List<Row> index = new ArrayList<>(rows.size());
        for (ChunkVector row : rows) {
            float[] values = row.embedding().values();
            if (values.length != header.dimensions()) {
                throw new IllegalStateException("Chunk " + row.accessionNo().value() + " " + row.itemId() + "#"
                        + row.ordinal() + " has " + values.length + " dimensions, expected " + header.dimensions());
            }
            for (float v : values) {
                buffer.putFloat(v);
            }
            index.add(new Row(row.accessionNo().value(), row.itemId(), row.ordinal(), sha256(row.text())));
        }
        byte[] vectors = buffer.array();
        Index file = new Index(FORMAT_VERSION, header.model(), header.dimensions(), header.documentPrefix(),
                header.chunkerVersion(), sha256(vectors), index);
        DefaultIndenter lf = new DefaultIndenter("  ", "\n");
        ObjectWriter writer = json.writer().with(new DefaultPrettyPrinter().withObjectIndenter(lf)
                .withArrayIndenter(lf));
        try {
            Files.createDirectories(dir);
            replace(dir.resolve(VECTORS), vectors);
            replace(dir.resolve(INDEX), (writer.writeValueAsString(file) + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write the vector snapshot " + dir, e);
        }
    }

    /**
     * @throws IllegalStateException if the files are missing, malformed, were made with another header, or the
     *         vectors do not match their hash
     */
    static Loaded read(Path dir, Header expected, JsonMapper json) {
        Path indexFile = dir.resolve(INDEX);
        Path vectorsFile = dir.resolve(VECTORS);
        if (!Files.isRegularFile(indexFile) || !Files.isRegularFile(vectorsFile)) {
            throw new IllegalStateException("No vector snapshot in " + dir.toAbsolutePath()
                    + ": run a local ingest with briefwise.research.embedding.source=ollama first");
        }
        Index index;
        byte[] bytes;
        try {
            index = json.readValue(Files.readString(indexFile, StandardCharsets.UTF_8), Index.class);
            bytes = Files.readAllBytes(vectorsFile);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the vector snapshot " + dir, e);
        } catch (RuntimeException e) {
            throw new IllegalStateException("Malformed vector snapshot index " + indexFile + ": " + e.getMessage(), e);
        }
        if (index.formatVersion() != FORMAT_VERSION) {
            throw new IllegalStateException("Vector snapshot " + dir + " has format " + index.formatVersion()
                    + ", expected " + FORMAT_VERSION);
        }
        Header actual = new Header(Objects.requireNonNullElse(index.model(), ""), index.dimensions(),
                Objects.requireNonNullElse(index.documentPrefix(), ""),
                Objects.requireNonNullElse(index.chunkerVersion(), ""));
        if (!actual.equals(expected)) {
            throw new IllegalStateException("Vector snapshot " + dir + " was made with " + actual + ", configured is "
                    + expected + ": re-embed with briefwise.research.embedding.source=ollama");
        }
        List<Row> rows = index.rows() == null ? List.of() : index.rows();
        if (bytes.length != (long) rows.size() * expected.dimensions() * Float.BYTES) {
            throw new IllegalStateException("Vector snapshot " + dir + ": " + bytes.length + " bytes for "
                    + rows.size() + " rows of " + expected.dimensions() + " dimensions");
        }
        if (!sha256(bytes).equals(index.vectorsSha256())) {
            throw new IllegalStateException("Vector snapshot " + vectorsFile + " does not match its SHA-256 in "
                    + INDEX + ": edited or truncated");
        }
        Map<String, Entry> entries = new HashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (entries.put(key(row.accessionNo(), row.itemId(), row.ordinal()), new Entry(i, row.textSha256()))
                    != null) {
                throw new IllegalStateException("Vector snapshot " + dir + " lists chunk " + row.accessionNo() + " "
                        + row.itemId() + "#" + row.ordinal() + " twice");
            }
        }
        float[] vectors = new float[rows.size() * expected.dimensions()];
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(vectors);
        return new Loaded(expected, Map.copyOf(entries), vectors);
    }

    /** Through a temporary file and a move, so a crash never leaves half a file. */
    private static void replace(Path target, byte[] content) throws IOException {
        Path temp = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
        try {
            Files.write(temp, content);
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
