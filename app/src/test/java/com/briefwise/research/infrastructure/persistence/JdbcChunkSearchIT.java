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
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.model.VectorScan;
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
 * Both candidate lists over {@code research_chunks}. Vector side (ADR 0030) on hashing vectors: ranking, every filter
 * (the filing-date window of ADR 0037 included),
 * the model filter, deterministic tie order, ANN equal to exact on a small table, and the HNSW index serving the
 * query shape. Keyword side (ADR 0036, V20): stemmed OR match ranked by matched words, the same filters, hits the
 * vector side cannot see (another word form, a number), stopword-only and tsquery-syntax questions, the GIN index.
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
        List<SearchHit> hits = search(SearchQuery.of("chip suppliers risk", 3), VectorScan.ANN);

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
        assertThat(top.sourceUrl()).contains("https://www.sec.gov/x");
        assertThat(hits).extracting(SearchHit::rank).containsExactly(1, 2, 3);
        assertThat(hits).extracting(SearchHit::similarity).isSortedAccordingTo((a, b) -> Double.compare(b, a));
        assertThat(top.similarity()).isBetween(0.0, 1.0);
    }

    @Test
    void chunks_of_another_model_are_never_returned() {
        List<SearchHit> hits = search(SearchQuery.of("chip suppliers risk", 20), VectorScan.ANN);

        assertThat(hits).hasSize(6).noneMatch(h -> h.ticker().equals(new Ticker("JPM")));
    }

    @Test
    void ticker_form_and_date_filters_apply_inside_the_scan() {
        SearchQuery chips = SearchQuery.of("chip suppliers", 5);

        assertThat(search(chips.withTickers(Set.of(new Ticker("MSFT"))), VectorScan.ANN))
                .extracting(SearchHit::ticker).containsOnly(new Ticker("MSFT")).hasSize(2);
        assertThat(search(new SearchQuery("chip suppliers", Set.of(), Set.of(FilingType.EIGHT_K), Optional.empty(), 5),
                VectorScan.ANN)).extracting(SearchHit::form).containsOnly(FilingType.EIGHT_K).hasSize(2);
        assertThat(search(new SearchQuery("chip suppliers", Set.of(new Ticker("AAPL"), new Ticker("MSFT")), Set.of(),
                Optional.of(LocalDate.parse("2026-10-01")), 5), VectorScan.ANN))
                .extracting(SearchHit::filedAt).allMatch(d -> !d.isBefore(LocalDate.parse("2026-10-01"))).hasSize(4);
        // both bounds inclusive (query rewriting, ADR 0037): only MSFT's 10-Q of 2026-10-28
        assertThat(search(chips.withFiled(LocalDate.parse("2026-10-28"), LocalDate.parse("2026-10-31")),
                VectorScan.ANN)).extracting(SearchHit::ticker).containsOnly(new Ticker("MSFT")).hasSize(2);
    }

    @Test
    void exact_search_equals_the_index_on_a_small_table_and_is_repeatable() {
        SearchQuery query = SearchQuery.of("revenue grew on demand", 5);

        List<UUID> ann = search(query, VectorScan.ANN).stream().map(SearchHit::chunkId).toList();
        List<UUID> exact = search(query, VectorScan.EXACT).stream().map(SearchHit::chunkId).toList();

        assertThat(ann).isEqualTo(exact).hasSize(5);
        assertThat(search(query, VectorScan.ANN).stream().map(SearchHit::chunkId).toList()).isEqualTo(ann);
    }

    @Test
    void equal_distances_come_in_chunk_id_order() {
        jdbc.update("DELETE FROM research_filings");
        store("KO", "0001628280-26-048466", FilingType.EIGHT_K, "2026-07-16", MODEL, "Same text.", "Same text.");

        List<SearchHit> hits = search(SearchQuery.of("same text", 2), VectorScan.ANN);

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

    @Test
    void keyword_hits_contain_a_query_word_rank_more_matched_words_first_and_pass_the_same_filters() {
        List<SearchHit> hits = keyword(SearchQuery.of("chip suppliers risk", 20));

        assertThat(hits).extracting(SearchHit::text).containsExactlyInAnyOrder(
                "Supply chain risk from chip suppliers in Asia.", "Chip suppliers raised memory prices.",
                "Chip suppliers limit datacenter capacity.");   // JPM is another model; no other chunk has a word
        assertThat(hits.getFirst().text()).isEqualTo("Supply chain risk from chip suppliers in Asia.");   // 3 words
        assertThat(hits).extracting(SearchHit::rank).containsExactly(1, 2, 3);
        // equal full-text rank: chunk id order, as on the vector side
        assertThat(hits.get(1).chunkId().toString()).isLessThan(hits.get(2).chunkId().toString());
        SearchHit top = hits.getFirst();
        assertThat(top.similarity()).isEqualTo(search(SearchQuery.of("chip suppliers risk", 1), VectorScan.ANN)
                .getFirst().similarity());   // cosine similarity, comparable with the vector side
        assertThat(top.itemId()).isEqualTo("1A");
        assertThat(top.accessionNo()).isEqualTo(new AccessionNo("0000320193-26-000026"));

        assertThat(keyword(SearchQuery.of("chip suppliers", 5).withTickers(Set.of(new Ticker("MSFT")))))
                .extracting(SearchHit::ticker).containsExactly(new Ticker("MSFT"));
        assertThat(keyword(new SearchQuery("chip suppliers", Set.of(), Set.of(FilingType.TEN_K),
                Optional.of(LocalDate.parse("2026-11-01")), 5))).hasSize(1);
        assertThat(keyword(SearchQuery.of("chip suppliers risk", 1))).hasSize(1);
        assertThat(keyword(SearchQuery.of("chip suppliers", 5).withFiled(LocalDate.parse("2026-04-30"),
                LocalDate.parse("2026-10-28")))).extracting(SearchHit::filedAt)
                .containsExactlyInAnyOrder(LocalDate.parse("2026-04-30"), LocalDate.parse("2026-10-28"));
    }

    @Test
    void keyword_search_finds_another_word_form_and_a_number_that_the_vector_side_misses() {
        jdbc.update("DELETE FROM research_filings");
        store("KO", "0001628280-26-048466", FilingType.TEN_K, "2026-02-20", MODEL,
                "Bottlers raised prices in every market.", "Impairment charges were 4.2 billion.");
        store("PG", "0000080424-26-000081", FilingType.TEN_K, "2026-08-04", MODEL,
                "Item 4 of Part 2 of the report of 2026.", "Commodity costs raised prices.");
        SearchQuery question = SearchQuery.of("Impairments of 4.2 billion?", 4);

        // the hashing vector knows only identical words split at the dot: "of" (3 times), "4" and "2" weigh more
        // than "4", "2" and "billion" ("impairments" is not "impairment")
        assertThat(search(question, VectorScan.ANN).getFirst().text()).startsWith("Item 4 of Part 2");
        // full text stems "impairments" and "impairment" to 'impair', keeps 4.2 as one lexeme, drops "of"
        assertThat(keyword(question)).extracting(SearchHit::text)
                .containsExactly("Impairment charges were 4.2 billion.");
    }

    @Test
    void a_stopword_only_question_has_no_keyword_hits_and_tsquery_syntax_is_only_text() {
        assertThat(keyword(SearchQuery.of("What is it and why was it?", 5))).isEmpty();
        // quotes, backslashes and operators become words or nothing, never tsquery syntax (no error)
        assertThat(keyword(SearchQuery.of("Apple's chip \\ suppliers' | !risk & (prices):*", 5)))
                .extracting(SearchHit::ticker).contains(new Ticker("AAPL"));
    }

    @Test
    void the_keyword_query_is_served_by_the_gin_index() {
        List<String> plan = transactions.execute(status -> {
            jdbc.execute("SET LOCAL enable_seqscan = off");   // tiny table, as for HNSW above
            return jdbc.queryForList("""
                    EXPLAIN SELECT id FROM research_chunks
                    WHERE search_text @@ to_tsquery('english', 'chip | supplier') AND embedding_model = ?""",
                    String.class, MODEL);
        });

        assertThat(String.join("\n", plan)).contains("research_chunks_search_text_idx");
    }

    private List<SearchHit> search(SearchQuery query, VectorScan scan) {
        Embedding vector = HashingDocumentEmbedder.vector(query.text());
        return search.nearest(query, vector, MODEL, scan, query.topK());
    }

    private List<SearchHit> keyword(SearchQuery query) {
        return search.keyword(query, HashingDocumentEmbedder.vector(query.text()), MODEL, query.topK());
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
