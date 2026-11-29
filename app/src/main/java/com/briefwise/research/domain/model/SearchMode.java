package com.briefwise.research.domain.model;

/**
 * How filing chunks are ranked (ADR 0036). {@code VECTOR}: cosine similarity of the embeddings (meaning).
 * {@code KEYWORD}: Postgres full-text match of the question's words, ranked by {@code ts_rank_cd} (exact terms).
 * {@code HYBRID}: both candidate lists fused by reciprocal rank ({@link HybridRanker}).
 */
public enum SearchMode { VECTOR, KEYWORD, HYBRID }
