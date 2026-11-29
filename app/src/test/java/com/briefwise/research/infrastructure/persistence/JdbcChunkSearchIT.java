package com.briefwise.research.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.research.HashingDocumentEmbedder;
import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.Cik;
import com.briefwise.research.domain.model.ContentHash;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.Filing;
import com.briefwise.research.domain.model.FilingChunk;
import com.briefwise.research.domain.model.FilingRef;
import com.briefwise.research.domain.model.FilingSection;
import com.briefwise.research.domain.model.FilingType;
import com.briefwise.research.domain.model.ScreenedSection;
import com.briefwise.research.domain.model.Screening;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.port.ChunkRepository;
import com.briefwise.research.domain.port.ChunkSearch;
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
 * Vector search over {@code research_chunks} (ADR 0030) on hashing vectors: ranking, every filter, the model filter,
 * deterministic tie order, ANN equal to exact on a small table, and the HNSW index serving the query shape.
 */
class JdbcChunkSearchIT extends AbstractIntegrationTest {

    private static final String VERSION = "chunks-1/512-64-100";
    private static final String MODEL = HashingDocumentEmbedder.MODEL;

    @Autowired
    ChunkSearch search;

    @Autowired
    ChunkRepository chunks;

    @Autowired
    FilingRepository filings;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transactions;

    @BeforeEach
    void seed() {
        jdbc.update("DELETE FROM research_filings");
        store("AAPL", "0000320193-26-000026", FilingType.TEN_K, "2026-11-03", MODEL,
                "Supply chain risk from chip suppliers in Asia.", "Services revenue grew on advertising.");
        store("AAPL", "0000320193-26-000011", FilingType.EIGHT_K, "2026-04-30", MODEL,
                "Quarterly revenue rose on iPhone demand.", "Chip suppliers raised memory prices.");
        store("MSFT", "0001193125-26-436133", FilingType.TEN_Q, "2026-10-28", MODEL,
                "Azure cloud revenue grew on AI demand.", "Chip suppliers limit datacenter capacity.");
        store("JPM", "0001628280-26-065582", FilingType.EIGHT_K, "2026-10-13", "other-model",
                "Chip suppliers risk for chip suppliers.", "Credit costs rose.");
    }

    @Test
    void closest_chunks_first_with_rank_similarity_and_provenance() {
        List<SearchHit> hits = search(SearchQuery.of("chip suppliers risk", 3), SearchMode.ANN);

        assertThat(hits).hasSize(3);
        SearchHit top = hits.getFirst();
        assertThat(top.text()).isEqualTo("Supply chain risk from chip suppliers in Asia.");
        assertThat(top.rank()).isEqualTo(1);
        assertThat(top.ticker()).isEqualTo(new Ticker("AAPL"));
        assertThat(top.accessionNo()).isEqualTo(new AccessionNo("0000320193-26-000026"));
        assertThat(top.form()).isEqualTo(FilingType.TEN_K);
        assertThat(top.filedAt()).isEqualTo(LocalDate.parse("2026-11-03"));
        assertThat(top.itemId()).isEqualTo("1A");
        assertThat(top.sectionTitle()).isEqualTo("Risk Factors");
        assertThat(hits).extracting(SearchHit::rank).containsExactly(1, 2, 3);
        assertThat(hits).extracting(SearchHit::similarity).isSortedAccordingTo((a, b) -> Double.compare(b, a));
        assertThat(top.similarity()).isBetween(0.0, 1.0);
    }

    @Test
    void chunks_of_another_model_are_never_returned() {
        List<SearchHit> hits = search(SearchQuery.of("chip suppliers risk", 20), SearchMode.ANN);

        assertThat(hits).hasSize(6).noneMatch(h -> h.ticker().equals(new Ticker("JPM")));
    }

    @Test
    void ticker_form_and_date_filters_apply_inside_the_scan() {
        SearchQuery chips = SearchQuery.of("chip suppliers", 5);

        assertThat(search(chips.withTickers(Set.of(new Ticker("MSFT"))), SearchMode.ANN))
                .extracting(SearchHit::ticker).containsOnly(new Ticker("MSFT")).hasSize(2);
        assertThat(search(new SearchQuery("chip suppliers", Set.of(), Set.of(FilingType.EIGHT_K), Optional.empty(), 5),
                SearchMode.ANN)).extracting(SearchHit::form).containsOnly(FilingType.EIGHT_K).hasSize(2);
        assertThat(search(new SearchQuery("chip suppliers", Set.of(new Ticker("AAPL"), new Ticker("MSFT")), Set.of(),
                Optional.of(LocalDate.parse("2026-10-01")), 5), SearchMode.ANN))
                .extracting(SearchHit::filedAt).allMatch(d -> !d.isBefore(LocalDate.parse("2026-10-01"))).hasSize(4);
    }

    @Test
    void exact_search_equals_the_index_on_a_small_table_and_is_repeatable() {
        SearchQuery query = SearchQuery.of("revenue grew on demand", 5);

        List<UUID> ann = search(query, SearchMode.ANN).stream().map(SearchHit::chunkId).toList();
        List<UUID> exact = search(query, SearchMode.EXACT).stream().map(SearchHit::chunkId).toList();

        assertThat(ann).isEqualTo(exact).hasSize(5);
        assertThat(search(query, SearchMode.ANN).stream().map(SearchHit::chunkId).toList()).isEqualTo(ann);
    }

    @Test
    void equal_distances_come_in_chunk_id_order() {
        jdbc.update("DELETE FROM research_filings");
        store("KO", "0001628280-26-048466", FilingType.EIGHT_K, "2026-07-16", MODEL, "Same text.", "Same text.");

        List<SearchHit> hits = search(SearchQuery.of("same text", 2), SearchMode.ANN);

        assertThat(hits).hasSize(2);
        assertThat(hits.get(0).similarity()).isEqualTo(hits.get(1).similarity());
        // Postgres orders uuid as unsigned bytes, i.e. as the lower-case hex text; Java's UUID.compareTo is signed
        assertThat(hits.get(0).chunkId().toString()).isLessThan(hits.get(1).chunkId().toString());
    }

    @Test
    void the_inner_query_shape_is_served_by_the_hnsw_index() {
        String vector = PgVectorText.format(HashingDocumentEmbedder.vector("chip suppliers risk"));

        List<String> plan = transactions.execute(status -> {
            // tiny table: the planner would rather scan it; this shows the index serves the query shape. With a
            // ticker filter the planner may also take the (ticker, filed_at) index and sort: exact, and fine.
            jdbc.execute("SET LOCAL enable_seqscan = off");
            return jdbc.queryForList("""
                    EXPLAIN SELECT id FROM research_chunks WHERE embedding_model = ?
                    ORDER BY embedding <=> ?::vector LIMIT 5""", String.class, MODEL, vector);
        });

        assertThat(String.join("\n", plan)).contains("research_chunks_embedding_idx");
    }

    private List<SearchHit> search(SearchQuery query, SearchMode mode) {
        Embedding vector = HashingDocumentEmbedder.vector(query.text());
        return search.search(query, vector, MODEL, mode);
    }

    private void store(String ticker, String accession, FilingType form, String filedAt, String model,
                       String riskText, String otherText) {
        List<ScreenedSection> sections = List.of(
                new ScreenedSection(UUID.randomUUID(), new FilingSection("1A", "Risk Factors", riskText),
                        Screening.CLEAN),
                new ScreenedSection(UUID.randomUUID(), new FilingSection("7", "MD&A", otherText), Screening.CLEAN));
        FilingRef ref = new FilingRef(new AccessionNo(accession), new Cik("320193"), form, LocalDate.parse(filedAt),
                Optional.empty(), "doc.htm", Set.of());
        Filing filing = new Filing(UUID.randomUUID(), new Ticker(ticker), ref, "https://www.sec.gov/x",
                "html-2/sections-2", ContentHash.of(sections.stream().map(ScreenedSection::section).toList()),
                sections);
        filings.insert(filing);
        chunks.replace(filing, VERSION, model, sections.stream()
                .map(s -> new FilingChunk(UUID.randomUUID(), s.id(), 0, s.section().text(), 8,
                        HashingDocumentEmbedder.vector(s.section().text())))
                .toList());
    }
}
