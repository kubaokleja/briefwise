package com.briefwise.research.infrastructure.persistence;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.FilingType;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.port.ChunkSearch;
import com.briefwise.shared.domain.model.Ticker;
import java.sql.Date;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nearest-neighbour search over {@code research_chunks} (ADR 0030), plain SQL.
 * <ul>
 *   <li>The inner query is the shape the HNSW index serves: {@code ORDER BY embedding <=> q LIMIT k} with the
 *       filters in {@code WHERE}. Cosine distance {@code <=>} is {@code 1 - cosine similarity}.</li>
 *   <li>{@code hnsw.ef_search = 100}: the graph walk keeps 100 candidates (default 40), well above k.
 *       {@code hnsw.iterative_scan = strict_order}: when filters drop candidates the scan continues instead of
 *       returning fewer than k (post-filtering), and results stay in exact distance order.</li>
 *   <li>{@link SearchMode#EXACT} turns index scans off for this transaction: a full scan and sort, the reference the
 *       eval measures ANN recall against.</li>
 *   <li>The outer query joins section and filing for the k hits only, and orders equal distances by chunk id, so
 *       the result is deterministic (ADR 0035) without stopping the index from serving the inner query.</li>
 * </ul>
 * {@code SET LOCAL} lasts until the end of the transaction, so the method runs in its own (read-only) one.
 */
@Component
class JdbcChunkSearch implements ChunkSearch {

    static final int EF_SEARCH = 100;

    private final JdbcTemplate jdbc;

    JdbcChunkSearch(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SearchHit> search(SearchQuery query, Embedding vector, String model, SearchMode mode) {
        if (mode == SearchMode.EXACT) {
            jdbc.execute("SET LOCAL enable_indexscan = off");
        } else {
            jdbc.execute("SET LOCAL hnsw.ef_search = " + EF_SEARCH);
            jdbc.execute("SET LOCAL hnsw.iterative_scan = strict_order");
        }
        String text = PgVectorText.format(vector);
        StringBuilder where = new StringBuilder("embedding_model = ?");
        List<Object> args = new ArrayList<>();
        args.add(text);
        args.add(model);
        if (!query.tickers().isEmpty()) {
            where.append(" AND ticker IN (").append(placeholders(query.tickers().size())).append(')');
            query.tickers().stream().map(Ticker::symbol).sorted().forEach(args::add);
        }
        if (!query.forms().isEmpty()) {
            where.append(" AND form IN (").append(placeholders(query.forms().size())).append(')');
            query.forms().stream().map(FilingType::form).sorted().forEach(args::add);
        }
        query.filedFrom().ifPresent(from -> {
            where.append(" AND filed_at >= ?");
            args.add(Date.valueOf(from));
        });
        args.add(text);
        args.add(query.topK());
        AtomicInteger rank = new AtomicInteger();
        return jdbc.query("""
                SELECT h.id, h.ticker, f.accession_no, h.form, h.filed_at, s.item_id, s.title, h.ordinal, h.text,
                       1 - h.distance AS similarity
                FROM (SELECT id, section_id, filing_id, ordinal, ticker, form, filed_at, text,
                             embedding <=> ?::vector AS distance
                      FROM research_chunks
                      WHERE %s
                      ORDER BY embedding <=> ?::vector
                      LIMIT ?) h
                JOIN research_filing_sections s ON s.id = h.section_id
                JOIN research_filings f ON f.id = h.filing_id
                ORDER BY h.distance, h.id""".formatted(where),
                (rs, row) -> new SearchHit(rs.getObject("id", UUID.class), new Ticker(rs.getString("ticker")),
                        new AccessionNo(rs.getString("accession_no")),
                        FilingType.fromForm(rs.getString("form")).orElseThrow(),
                        rs.getDate("filed_at").toLocalDate(), rs.getString("item_id"), rs.getString("title"),
                        rs.getInt("ordinal"), rs.getString("text"), rs.getDouble("similarity"),
                        rank.incrementAndGet()),
                args.toArray());
    }

    private static String placeholders(int n) {
        return String.join(", ", Collections.nCopies(n, "?"));
    }
}
