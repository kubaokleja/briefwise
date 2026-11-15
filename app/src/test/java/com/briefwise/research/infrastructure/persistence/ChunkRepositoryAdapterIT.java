package com.briefwise.research.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.research.HashingDocumentEmbedder;
import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.ChunkVector;
import com.briefwise.research.domain.model.Cik;
import com.briefwise.research.domain.model.ContentHash;
import com.briefwise.research.domain.model.Filing;
import com.briefwise.research.domain.model.FilingChunk;
import com.briefwise.research.domain.model.FilingRef;
import com.briefwise.research.domain.model.FilingSection;
import com.briefwise.research.domain.model.FilingType;
import com.briefwise.research.domain.model.ScreenedSection;
import com.briefwise.research.domain.model.Screening;
import com.briefwise.research.domain.port.ChunkRepository;
import com.briefwise.research.domain.port.ChunkRepository.ChunkCount;
import com.briefwise.research.domain.port.FilingRepository;
import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@code research_chunks} (V19, ADR 0030): replace and count per filing, exact vector round trip, cascade with the
 * sections, and the HNSW index with the per-query settings of ADR 0030.
 */
class ChunkRepositoryAdapterIT extends AbstractIntegrationTest {

    private static final String VERSION = "chunks-1/512-64-100";
    private static final String MODEL = HashingDocumentEmbedder.MODEL;
    private static final AccessionNo ACCESSION = new AccessionNo("0000320193-26-000026");
    private static final Ticker AAPL = new Ticker("AAPL");

    @Autowired
    ChunkRepository chunks;

    @Autowired
    FilingRepository filings;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transactions;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM research_filings");
    }

    @Test
    void chunks_are_replaced_per_filing_counted_by_version_and_read_back_exactly() {
        Filing filing = storedFiling("Supply chain risk.", "Revenue grew.");
        List<FilingChunk> rows = List.of(
                chunk(filing.sections().get(0), 0, "Supply chain risk."),
                chunk(filing.sections().get(0), 1, "Chip shortage."),
                chunk(filing.sections().get(1), 0, "Revenue grew."));

        chunks.replace(filing, VERSION, MODEL, rows);

        assertThat(chunks.count(filing.id(), VERSION, MODEL)).isEqualTo(new ChunkCount(3, 3));
        assertThat(chunks.count(filing.id(), "chunks-2/512-64-100", MODEL)).isEqualTo(new ChunkCount(3, 0));
        assertThat(chunks.count(filing.id(), VERSION, "other-model").upToDate()).isFalse();
        List<ChunkVector> vectors = chunks.vectors(VERSION, MODEL);
        assertThat(vectors).extracting(ChunkVector::itemId, ChunkVector::ordinal, ChunkVector::text)
                .containsExactly(tuple("1A", 0, "Supply chain risk."),
                        tuple("1A", 1, "Chip shortage."),
                        tuple("7", 0, "Revenue grew."));
        assertThat(vectors).extracting(ChunkVector::embedding)
                .containsExactlyElementsOf(rows.stream().map(FilingChunk::embedding).toList());   // bit for bit
        assertThat(jdbc.queryForObject("SELECT ticker || ' ' || form || ' ' || filed_at FROM research_chunks LIMIT 1",
                String.class)).isEqualTo("AAPL 10-K 2026-11-03");

        chunks.replace(filing, VERSION, MODEL, rows.subList(0, 1));
        assertThat(chunks.count(filing.id(), VERSION, MODEL)).isEqualTo(new ChunkCount(1, 1));
    }

    @Test
    void replacing_the_filing_removes_the_chunks_of_its_old_sections() {
        Filing filing = storedFiling("Supply chain risk.", "Revenue grew.");
        chunks.replace(filing, VERSION, MODEL, List.of(chunk(filing.sections().get(0), 0, "Supply chain risk.")));

        filings.replace(filing(UUID.randomUUID(), "Changed text.", "Revenue fell."));

        assertThat(chunks.count(filing.id(), VERSION, MODEL)).isEqualTo(new ChunkCount(0, 0));
    }

    @Test
    void nearest_neighbour_search_uses_the_hnsw_index_with_the_adr_settings() {
        Filing filing = storedFiling("Supply chain risk.", "Revenue grew.");
        chunks.replace(filing, VERSION, MODEL, List.of(
                chunk(filing.sections().get(0), 0, "Supply chain risk from chip suppliers."),
                chunk(filing.sections().get(1), 0, "Revenue grew in services.")));
        String query = PgVectorText.format(HashingDocumentEmbedder.vector("chip suppliers risk"));

        List<String> plan = transactions.execute(status -> {
            // tiny table: the planner would rather scan it; this shows the index serves the query shape. With a
            // ticker filter the planner may also take the (ticker, filed_at) index and sort: exact, and fine.
            jdbc.execute("SET LOCAL enable_seqscan = off");
            return jdbc.queryForList("EXPLAIN " + SEARCH_ALL_TICKERS, String.class, query, MODEL, query);
        });
        List<String> nearest = transactions.execute(status -> {
            jdbc.execute("SET LOCAL hnsw.ef_search = 100");
            jdbc.execute("SET LOCAL hnsw.iterative_scan = strict_order");
            return jdbc.queryForList("SELECT text FROM (" + SEARCH + ") hits", String.class, query, MODEL, "AAPL",
                    query);
        });

        assertThat(String.join("\n", plan)).contains("research_chunks_embedding_idx");
        assertThat(nearest).first().isEqualTo("Supply chain risk from chip suppliers.");
    }

    /** The query shapes of ADR 0030; slice 4 moves them into the search adapter. */
    private static final String SEARCH_ALL_TICKERS = """
            SELECT text, 1 - (embedding <=> ?::vector) AS similarity
            FROM research_chunks
            WHERE embedding_model = ?
            ORDER BY embedding <=> ?::vector
            LIMIT 5""";

    private static final String SEARCH = """
            SELECT text, 1 - (embedding <=> ?::vector) AS similarity
            FROM research_chunks
            WHERE embedding_model = ? AND ticker = ?
            ORDER BY embedding <=> ?::vector
            LIMIT 5""";

    private Filing storedFiling(String riskText, String mdaText) {
        Filing filing = filing(UUID.randomUUID(), riskText, mdaText);
        filings.insert(filing);
        return filing;
    }

    private static Filing filing(UUID id, String riskText, String mdaText) {
        List<ScreenedSection> sections = List.of(
                new ScreenedSection(UUID.randomUUID(), new FilingSection("1A", "Risk Factors", riskText),
                        Screening.CLEAN),
                new ScreenedSection(UUID.randomUUID(), new FilingSection("7", "MD&A", mdaText), Screening.CLEAN));
        FilingRef ref = new FilingRef(ACCESSION, new Cik("320193"), FilingType.TEN_K, LocalDate.parse("2026-11-03"),
                Optional.empty(), "aapl-20260926.htm", Set.of());
        return new Filing(id, AAPL, ref, "https://www.sec.gov/x", "html-2/sections-2",
                ContentHash.of(sections.stream().map(ScreenedSection::section).toList()), sections);
    }

    private static FilingChunk chunk(ScreenedSection section, int ordinal, String text) {
        return new FilingChunk(UUID.randomUUID(), section.id(), ordinal, text, text.split(" ").length,
                HashingDocumentEmbedder.vector(text));
    }
}
