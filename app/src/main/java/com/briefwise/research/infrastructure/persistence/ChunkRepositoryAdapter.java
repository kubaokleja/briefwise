package com.briefwise.research.infrastructure.persistence;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.ChunkVector;
import com.briefwise.research.domain.model.Filing;
import com.briefwise.research.domain.model.FilingChunk;
import com.briefwise.research.domain.model.SectionChunk;
import com.briefwise.research.domain.port.ChunkRepository;
import com.briefwise.shared.domain.model.Ticker;
import java.sql.Date;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code research_chunks} (V19, ADR 0030) over plain JDBC. Vectors travel as pgvector text with a {@code ?::vector}
 * cast. A filing's chunks are always replaced as a whole, in one transaction, so a filing never has chunks of two
 * chunker versions or models.
 */
@Component
@Transactional(readOnly = true)
class ChunkRepositoryAdapter implements ChunkRepository {

    private final JdbcTemplate jdbc;

    ChunkRepositoryAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public ChunkCount count(UUID filingId, String chunkerVersion, String embeddingModel) {
        return jdbc.queryForObject("""
                SELECT count(*) AS all_chunks,
                       count(*) FILTER (WHERE chunker_version = ? AND embedding_model = ?) AS current_chunks
                FROM research_chunks
                WHERE filing_id = ?""",
                (rs, row) -> new ChunkCount(rs.getInt("all_chunks"), rs.getInt("current_chunks")),
                chunkerVersion, embeddingModel, filingId);
    }

    @Override
    @Transactional
    public void replace(Filing filing, String chunkerVersion, String embeddingModel, List<FilingChunk> chunks) {
        jdbc.update("DELETE FROM research_chunks WHERE filing_id = ?", filing.id());
        Date filedAt = Date.valueOf(filing.ref().filedAt());
        jdbc.batchUpdate("""
                INSERT INTO research_chunks (id, section_id, filing_id, ordinal, text, token_count, chunker_version,
                                             ticker, form, filed_at, embedding, embedding_model)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::vector, ?)""",
                chunks, 100, (ps, c) -> {
                    ps.setObject(1, c.id());
                    ps.setObject(2, c.sectionId());
                    ps.setObject(3, filing.id());
                    ps.setInt(4, c.ordinal());
                    ps.setString(5, c.text());
                    ps.setInt(6, c.tokenCount());
                    ps.setString(7, chunkerVersion);
                    ps.setString(8, filing.ticker().symbol());
                    ps.setString(9, filing.ref().type().form());
                    ps.setDate(10, filedAt);
                    ps.setString(11, PgVectorText.format(c.embedding()));
                    ps.setString(12, embeddingModel);
                });
    }

    @Override
    public List<ChunkVector> vectors(String chunkerVersion, String embeddingModel) {
        return jdbc.query("""
                SELECT f.accession_no, s.item_id, c.ordinal, c.text, c.embedding::text AS embedding
                FROM research_chunks c
                JOIN research_filing_sections s ON s.id = c.section_id
                JOIN research_filings f ON f.id = c.filing_id
                WHERE c.chunker_version = ? AND c.embedding_model = ?
                ORDER BY f.ticker, f.accession_no, s.ordinal, c.ordinal""",
                (rs, row) -> new ChunkVector(new AccessionNo(rs.getString("accession_no")), rs.getString("item_id"),
                        rs.getInt("ordinal"), rs.getString("text"), PgVectorText.parse(rs.getString("embedding"))),
                chunkerVersion, embeddingModel);
    }

    @Override
    public int total(String chunkerVersion, String embeddingModel) {
        Integer total = jdbc.queryForObject(
                "SELECT count(*) FROM research_chunks WHERE chunker_version = ? AND embedding_model = ?",
                Integer.class, chunkerVersion, embeddingModel);
        return total == null ? 0 : total;
    }

    @Override
    public List<SectionChunk> sectionChunks(AccessionNo accessionNo, String itemId, String chunkerVersion,
                                            String embeddingModel) {
        return jdbc.query("""
                SELECT c.id, f.ticker, c.ordinal, c.text
                FROM research_chunks c
                JOIN research_filing_sections s ON s.id = c.section_id
                JOIN research_filings f ON f.id = c.filing_id
                WHERE f.accession_no = ? AND s.item_id = ? AND c.chunker_version = ? AND c.embedding_model = ?
                ORDER BY c.ordinal""",
                (rs, row) -> new SectionChunk(rs.getObject("id", UUID.class), new Ticker(rs.getString("ticker")),
                        rs.getInt("ordinal"), rs.getString("text")),
                accessionNo.value(), itemId, chunkerVersion, embeddingModel);
    }
}
