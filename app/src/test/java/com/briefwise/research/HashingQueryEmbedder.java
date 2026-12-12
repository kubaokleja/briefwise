package com.briefwise.research;

import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.port.QueryEmbedder;

/**
 * Test-only {@link QueryEmbedder} (ADR 0029), the query side of {@link HashingDocumentEmbedder}, active with
 * {@code briefwise.research.embedding.provider=hashing} (the {@code test} profile, imported by
 * {@code AbstractIntegrationTest}). Same model name and feature hashing, so a query that shares words with a chunk
 * finds it: search ITs can rank any text without a model or recordings. No prefix.
 */
public class HashingQueryEmbedder implements QueryEmbedder {

    @Override
    public String model() {
        return HashingDocumentEmbedder.MODEL;
    }

    @Override
    public String prefix() {
        return "";
    }

    @Override
    public boolean live() {
        return false;
    }

    @Override
    public Embedding embed(String query) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("query must not be blank");
        }
        return HashingDocumentEmbedder.vector(query);
    }

    @Override
    public void ensureAvailable() {
    }
}
