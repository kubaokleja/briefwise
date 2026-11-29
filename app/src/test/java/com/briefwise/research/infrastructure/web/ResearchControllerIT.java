package com.briefwise.research.infrastructure.web;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.research.ResearchFacade;
import com.briefwise.shared.domain.model.Ticker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Mirrors the research cases in docs/api.http: search with filters (200), no match for the filter (200, empty), and
 * 400 for blank text, a malformed ticker, an unknown form and topK out of range. The test snapshot holds a synthetic
 * AAPL 10-K and 8-K; queries are embedded by the hashing fake. The 422 of a replay miss: ApiExceptionHandlerTest.
 */
class ResearchControllerIT extends AbstractIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ResearchFacade research;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void ingest() {
        jdbc.update("DELETE FROM research_filings");
        research.ingestFiling(new Ticker("AAPL"), "0000320193-26-000026");
        research.ingestFiling(new Ticker("AAPL"), "0000320193-26-000024");
    }

    @Test
    void search_returns_ranked_hits_with_provenance() throws Exception {
        mvc.perform(get("/api/research/search").param("q", "Who sells smartphones worldwide?")
                        .param("ticker", "aapl").param("form", "10-K").param("topK", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].rank").value(1))
                .andExpect(jsonPath("$[0].ticker").value("AAPL"))
                .andExpect(jsonPath("$[0].accessionNo").value("0000320193-26-000026"))
                .andExpect(jsonPath("$[0].form").value("10-K"))
                .andExpect(jsonPath("$[0].itemId").value("1"))
                .andExpect(jsonPath("$[0].filedAt").value("2026-11-03"))
                .andExpect(jsonPath("$[0].text").isString())
                .andExpect(jsonPath("$[*].form", everyItem(is("10-K"))));
    }

    @Test
    void every_search_mode_is_served_case_insensitively() throws Exception {
        for (String mode : new String[] {"vector", "KEYWORD", "Hybrid"}) {
            mvc.perform(get("/api/research/search").param("q", "Who sells smartphones worldwide?")
                            .param("ticker", "AAPL").param("topK", "3").param("mode", mode))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].rank").value(1))
                    .andExpect(jsonPath("$[*].ticker", everyItem(is("AAPL"))));
        }
    }

    @Test
    void a_filter_without_matching_filings_is_an_empty_list() throws Exception {
        mvc.perform(get("/api/research/search").param("q", "smartphones").param("ticker", "KO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/research/search").param("q", "smartphones").param("filedFrom", "2027-01-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void invalid_input_is_400() throws Exception {
        mvc.perform(get("/api/research/search")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/research/search").param("q", "  ")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/research/search").param("q", "x").param("ticker", "not a ticker!"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/research/search").param("q", "x").param("form", "S-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown form: S-1"));
        mvc.perform(get("/api/research/search").param("q", "x").param("topK", "21"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/research/search").param("q", "x").param("filedFrom", "yesterday"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/research/search").param("q", "x").param("mode", "bm25"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown search mode: bm25 (vector, keyword or hybrid)"));
    }
}
