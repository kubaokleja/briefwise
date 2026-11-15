-- Context: research. Embedded chunks of filing sections (M2 slice 3, ADR 0027 chunking, ADR 0028 model,
-- ADR 0030 storage). Own table instead of Spring AI PgVectorStore: real filter columns, foreign keys, versions.
-- Sections flagged by the injection screen (ADR 0013) are never chunked, so retrieval can never return them.

CREATE TABLE research_chunks (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    section_id      UUID NOT NULL REFERENCES research_filing_sections (id) ON DELETE CASCADE,
                                                        -- a replaced filing swaps its sections, chunks go with them
    filing_id       UUID NOT NULL REFERENCES research_filings (id) ON DELETE CASCADE,
    ordinal         INT NOT NULL CHECK (ordinal >= 0),  -- order inside the section
    text            TEXT NOT NULL CHECK (length(btrim(text)) > 0),   -- the clean passage; the header is not stored
    token_count     INT NOT NULL CHECK (token_count > 0),            -- jtokkit cl100k_base, text only
    chunker_version VARCHAR(64) NOT NULL,               -- e.g. chunks-1/512-64-100; another version = stale
    ticker          VARCHAR(16) NOT NULL,               -- copied from the filing: search filters need no join
    form            VARCHAR(8) NOT NULL CHECK (form IN ('10-K', '10-Q', '8-K')),
    filed_at        DATE NOT NULL,
    embedding       vector(768) NOT NULL,               -- nomic-embed-text; another dimension needs a migration
    embedding_model VARCHAR(128) NOT NULL,              -- every search filters on it: models never mix
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (section_id, ordinal)                        -- serves loading a section's chunks in order
);

-- Serves replacing and counting the chunks of one filing.
CREATE INDEX research_chunks_filing_idx ON research_chunks (filing_id);
-- Serves the metadata filters of search (M2 slice 4): ticker, filed after.
CREATE INDEX research_chunks_ticker_idx ON research_chunks (ticker, filed_at);
-- No B-tree on embedding_model (ADR 0031): it holds one value, so it filters nothing, and the planner took it
-- (then sorted every row) instead of the HNSW index (found in ChunkRepositoryAdapterIT, 2026-11-15).

-- Approximate nearest neighbours by cosine distance (<=>). HNSW builds a layered graph of near neighbours: a search
-- walks it from the top instead of comparing the query with every row. m = links per node, ef_construction = the
-- candidate list while building (pgvector defaults). Queries set hnsw.ef_search = 100 and iterative_scan per
-- transaction (ADR 0030), so filtered queries still fill top-k.
CREATE INDEX research_chunks_embedding_idx ON research_chunks
    USING hnsw (embedding vector_cosine_ops) WITH (m = 16, ef_construction = 64);
