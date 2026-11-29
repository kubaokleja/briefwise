-- Context: research. Keyword side of hybrid search (M2 slice 5, ADR 0036): Postgres full-text search over the chunk
-- text. The 'english' config stems words ("revenues" -> "revenu") and drops stopwords; to_tsvector with a fixed
-- config is immutable, so Postgres can keep the column itself (GENERATED ... STORED): ingest and the vector snapshots
-- stay unchanged, and an existing row is filled when this migration runs. Changing the config needs a new migration.

ALTER TABLE research_chunks
    ADD COLUMN search_text tsvector GENERATED ALWAYS AS (to_tsvector('english', text)) STORED;

-- Serves the keyword query of search: search_text @@ (OR of the question's lexemes), ranked by ts_rank_cd. GIN maps
-- each lexeme to the rows that contain it, so only chunks with at least one query word are ranked.
CREATE INDEX research_chunks_search_text_idx ON research_chunks USING gin (search_text);
