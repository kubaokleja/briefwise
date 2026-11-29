package com.briefwise.research.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * The lookup key of a recorded query embedding (ADR 0029): SHA-256 over model, query prefix and the normalised
 * query, with a unit separator between the parts (as ADR 0015's replay key). Normalisation is NFC plus collapsed and
 * trimmed whitespace; case and punctuation are kept, because the model sees them. The prefix is part of the key, so
 * a prefix change is a miss, never a vector embedded with another prefix.
 */
public record QueryEmbeddingKey(String hash) {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final char SEPARATOR = '\u001F';
    private static final int MAX_PROMPT_VERSION = 32;   // ai_generation_log.prompt_version VARCHAR(32)

    public QueryEmbeddingKey {
        if (hash == null || !hash.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("query embedding key must be 64 lowercase hex characters: " + hash);
        }
    }

    public static QueryEmbeddingKey of(String model, String prefix, String query) {
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("model must not be blank");
        }
        if (prefix == null || query == null) {
            throw new IllegalArgumentException("prefix and query must not be null");
        }
        return new QueryEmbeddingKey(sha256(model + SEPARATOR + prefix + SEPARATOR + normalize(query)));
    }

    /** NFC, every whitespace run to one space, trimmed. */
    public static String normalize(String query) {
        return WHITESPACE.matcher(Normalizer.normalize(query, Normalizer.Form.NFC)).replaceAll(" ").strip();
    }

    /**
     * What {@code ai_generation_log.prompt_version} records for a query embedding (ADR 0028): the trimmed prefix when
     * it is short (nomic {@code search_query:}), else {@code prefix-} and 12 hex digits of its SHA-256 (an instruction
     * prefix such as qwen3's), or {@code no-prefix}.
     */
    public static String promptVersion(String prefix) {
        String trimmed = normalize(prefix);
        if (trimmed.isEmpty()) {
            return "no-prefix";
        }
        return trimmed.length() <= MAX_PROMPT_VERSION ? trimmed : "prefix-" + sha256(prefix).substring(0, 12);
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    @Override
    public String toString() {
        return hash;
    }
}
