package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Which golden set a retrieval run measured (ADR 0035, the ADR 0022 rule): case count and SHA-256 over the parsed
 * cases in file order (id, kind, question, sorted tickers, anchors). Notes and formatting do not count; any label
 * change does, and makes a baseline not comparable.
 */
public record RagGoldenFingerprint(int cases, String sha256) {

    private static final char FIELD = '\u001F';

    public RagGoldenFingerprint {
        if (cases < 0 || sha256 == null || !sha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("invalid golden fingerprint: " + cases + " " + sha256);
        }
    }

    public static RagGoldenFingerprint of(List<RagGoldenCase> cases) {
        String canonical = cases.stream().map(RagGoldenFingerprint::line).collect(Collectors.joining("\n"));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return new RagGoldenFingerprint(cases.size(), HexFormat.of().formatHex(digest));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static String line(RagGoldenCase c) {
        String tickers = c.tickers().stream().map(Ticker::symbol).sorted().collect(Collectors.joining(","));
        String anchors = c.anchors().stream()
                .map(a -> a.accessionNo().value() + FIELD + a.itemId() + FIELD + a.span())
                .collect(Collectors.joining(String.valueOf(FIELD) + FIELD));
        return c.id() + FIELD + c.kind() + FIELD + c.question() + FIELD + tickers + FIELD + anchors;
    }
}
