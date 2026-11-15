package com.briefwise.research;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.ChunkInput;
import com.briefwise.research.domain.model.EmbeddedDocument;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.port.DocumentEmbedder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Test-only {@link DocumentEmbedder} (ADR 0029), active with {@code briefwise.research.embedding.source=hashing}
 * (the {@code test} profile, imported by {@code AbstractIntegrationTest}). Feature hashing: every lower-cased word is
 * hashed to one of 768 dimensions (with a sign from another bit of the hash) and the vector is L2-normalised. Texts
 * that share words come out closer, so ordering tests mean something; it knows nothing about meaning, and needs no
 * model or download. Deterministic.
 */
public class HashingDocumentEmbedder implements DocumentEmbedder {

    public static final String MODEL = "test-hashing-768";
    public static final int DIMENSIONS = 768;
    private static final Pattern WORD = Pattern.compile("[^\\p{L}\\p{N}]+");

    private final AtomicInteger calls = new AtomicInteger();

    @Override
    public String model() {
        return MODEL;
    }

    @Override
    public EmbeddedDocument embed(AccessionNo accessionNo, List<ChunkInput> chunks) {
        calls.incrementAndGet();
        return new EmbeddedDocument(chunks.stream().map(c -> vector(c.headedText())).toList(), 0, 1, Duration.ZERO);
    }

    /** How often {@link #embed} was called since the context started. */
    public int calls() {
        return calls.get();
    }

    public static Embedding vector(String text) {
        float[] values = new float[DIMENSIONS];
        for (String word : WORD.split(text.toLowerCase(Locale.ROOT))) {
            if (word.isEmpty()) {
                continue;
            }
            int hash = murmurish(word);
            values[Math.floorMod(hash, DIMENSIONS)] += (hash & 0x4000_0000) == 0 ? 1f : -1f;
        }
        double norm = 0;
        for (float v : values) {
            norm += v * v;
        }
        if (norm == 0) {
            values[0] = 1f;
            return new Embedding(values);
        }
        float scale = (float) (1 / Math.sqrt(norm));
        for (int i = 0; i < values.length; i++) {
            values[i] *= scale;
        }
        return new Embedding(values);
    }

    /** FNV-1a over UTF-8, then a final mix: stable across JVMs, unlike {@code String.hashCode} spreading. */
    private static int murmurish(String word) {
        int h = 0x811c9dc5;
        for (byte b : word.getBytes(StandardCharsets.UTF_8)) {
            h ^= b & 0xff;
            h *= 0x01000193;
        }
        h ^= h >>> 16;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        return h;
    }
}
