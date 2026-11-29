package com.briefwise.research.domain.model;

/**
 * How the vector side finds its nearest neighbours (ADR 0030). {@code ANN}: the HNSW index with iterative scan, what
 * users get. {@code EXACT}: a full scan and sort by distance, 100 % recall by construction; only the retrieval eval
 * uses it, to measure how much of the exact top-k the index returns (ANN recall).
 */
public enum VectorScan { ANN, EXACT }
