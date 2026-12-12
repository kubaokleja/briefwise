package com.briefwise.research.infrastructure.persistence;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.FilingType;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.model.VectorScan;
import com.briefwise.research.domain.port.ChunkSearch;
import com.briefwise.shared.domain.model.Ticker;
import java.sql.Date;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The two candidate lists of filing search over {@code research_chunks}, plain SQL.
 * <p>
 * Vector side (ADR 0030):
 * <ul>
 *   <li>The inner query is the shape the HNSW index serves: {@code ORDER BY embedding <=> q LIMIT k} with the
 *       filters in {@code WHERE}. Cosine distance {@code <=>} is {@code 1 - cosine similarity}.</li>
 *   <li>{@code hnsw.ef_search = 100}: the graph walk keeps 100 candidates (default 40), above every limit.
 *       {@code hnsw.iterative_scan = strict_order}: when filters drop candidates the scan continues instead of
 *       returning fewer than k (post-filtering), and results stay in exact distance order.</li>
 *   <li>{@link VectorScan#EXACT} turns index scans off for this transaction: a full scan and sort, the reference the
 *       eval measures ANN recall against.</li>
 * </ul>
 * Keyword side (ADR 0036): the question goes through the same {@code english} config as the generated
 * {@code search_text} column (stemmed, stopwords dropped); its lexemes are joined with {@code |} (OR: any word
 * matches, more words rank higher) and quoted, so a lexeme is never parsed as tsquery syntax. The GIN index finds
 * the matching chunks; {@code ts_rank_cd} (cover density: matched terms and how close they are, no IDF, no length
 * normalisation: chunks are of similar size) ranks them.
 * <p>
 * Both outer queries join section and filing for the k hits only and order ties by chunk id, so results are
 * deterministic (ADR 0035). {@code SET LOCAL} lasts until the end of the transaction, so each method runs in its own
 * (read-only) one.
 */
@Component
class JdbcChunkSearch implements ChunkSearch {

    static final int EF_SEARCH = 100;

    private static final String HIT_COLUMNS = """
            h.id, h.ticker, f.accession_no, h.form, h.filed_at, s.item_id, s.title, h.ordinal, h.text,
            1 - h.distance AS similarity, f.source_url""";
    private static final String JOIN_PROVENANCE = """
            JOIN research_filing_sections s ON s.id = h.section_id
            JOIN research_filings f ON f.id = h.filing_id""";

    private final JdbcTemplate jdbc;

    JdbcChunkSearch(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SearchHit> nearest(SearchQuery query, Embedding vector, String model, VectorScan scan, int limit) {
        if (scan == VectorScan.EXACT) {
            jdbc.execute("SET LOCAL enable_indexscan = off");
        } else {
            jdbc.execute("SET LOCAL hnsw.ef_search = " + EF_SEARCH);
            jdbc.execute("SET LOCAL hnsw.iterative_scan = strict_order");
        }
        String text = PgVectorText.format(vector);
        List<Object> args = new ArrayList<>(List.of(text));
        String where = filters(query, model, args);
        args.add(text);
        args.add(limit);
        return jdbc.query("""
                SELECT %s
                FROM (SELECT id, section_id, filing_id, ordinal, ticker, form, filed_at, text,
                             embedding <=> ?::vector AS distance
                      FROM research_chunks
                      WHERE %s
                      ORDER BY embedding <=> ?::vector
                      LIMIT ?) h
                %s
                ORDER BY h.distance, h.id""".formatted(HIT_COLUMNS, where, JOIN_PROVENANCE),
                hits(), args.toArray());
    }

    @Override
    @Transactional(readOnly = true)
    public List<SearchHit> keyword(SearchQuery query, Embedding vector, String model, int limit) {
        List<Object> args = new ArrayList<>(List.of(query.text(), PgVectorText.format(vector)));
        String where = filters(query, model, args);
        args.add(limit);
        return jdbc.query("""
                WITH q AS (
                    SELECT (SELECT string_agg('''' || replace(replace(lexeme, '\', '\\'), '''', '''''') || '''',
                                              ' | ')
                            FROM unnest(tsvector_to_array(to_tsvector('english', ?))) AS lexeme)::tsquery AS terms)
                SELECT %s
                FROM (SELECT c.id, c.section_id, c.filing_id, c.ordinal, c.ticker, c.form, c.filed_at, c.text,
                             ts_rank_cd(c.search_text, q.terms) AS score,
                             c.embedding <=> ?::vector AS distance
                      FROM research_chunks c CROSS JOIN q
                      WHERE c.search_text @@ q.terms AND %s
                      ORDER BY score DESC, c.id
                      LIMIT ?) h
                %s
                ORDER BY h.score DESC, h.id""".formatted(HIT_COLUMNS, where, JOIN_PROVENANCE),
                hits(), args.toArray());
    }

    /** The model filter and the query's filters, unqualified columns of {@code research_chunks}. */
    private static String filters(SearchQuery query, String model, List<Object> args) {
        StringBuilder where = new StringBuilder("embedding_model = ?");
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
        query.filedUntil().ifPresent(until -> {
            where.append(" AND filed_at <= ?");
            args.add(Date.valueOf(until));
        });
        return where.toString();
    }

    /** Ranks from 1 in row order; a new mapper (and counter) per query. */
    private static RowMapper<SearchHit> hits() {
        AtomicInteger rank = new AtomicInteger();
        return (rs, row) -> new SearchHit(rs.getObject("id", UUID.class), new Ticker(rs.getString("ticker")),
                new AccessionNo(rs.getString("accession_no")),
                FilingType.fromForm(rs.getString("form")).orElseThrow(),
                rs.getDate("filed_at").toLocalDate(), rs.getString("item_id"), rs.getString("title"),
                rs.getInt("ordinal"), rs.getString("text"), rs.getDouble("similarity"), rank.incrementAndGet(),
                Optional.ofNullable(rs.getString("source_url")));
    }

    private static String placeholders(int n) {
        return String.join(", ", Collections.nCopies(n, "?"));
    }
}
