package com.briefwise.research.infrastructure.web;

import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.briefwise.AbstractIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Mirrors the research answer cases in docs/api.http, in the {@code test} profile as CI runs it (replay,
 * {@code on-miss: fail}): a refused question (200) reloaded by id, 400 for a blank question or a malformed ticker, 404
 * for an unknown id, 429 with the budget used up and 422 for an unrecorded input. The answered case:
 * {@code ResearchAnswerFacadeIT}. AAPL gets two far-future closes, so it always has a daily move as a source.
 */
class ResearchAnswerControllerIT extends AbstractIntegrationTest {

    private static final String ASK = "/api/research/answers";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        WIREMOCK.resetAll();
        jdbc.update("DELETE FROM ai_daily_usage");
        insertClose("2099-01-02", "200.00");
        insertClose("2099-01-05", "190.00");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM daily_prices WHERE trade_date >= '2099-01-01'");
        jdbc.update("DELETE FROM ai_daily_usage");
    }

    private void insertClose(String date, String close) {
        jdbc.update("""
                INSERT INTO daily_prices (instrument_id, trade_date, close, volume)
                SELECT id, ?::date, ?::numeric, 1000 FROM instruments WHERE ticker = 'AAPL'
                """, date, close);
    }

    @Test
    void a_forecast_question_is_refused_and_can_be_reloaded() throws Exception {
        String body = mvc.perform(post(ASK).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\": \"Will Apple recover next week?\", \"ticker\": \"aapl\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUSED"))
                .andExpect(jsonPath("$.refusalRule").value("NO_FORECAST"))
                .andExpect(jsonPath("$.tickers[0]").value("AAPL"))
                .andExpect(jsonPath("$.aiGenerated").value(false))
                .andExpect(jsonPath("$.confidence").isEmpty())
                .andExpect(jsonPath("$.claims", hasSize(0)))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");

        mvc.perform(get(ASK + "/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.status").value("REFUSED"));
        WIREMOCK.verify(0, postRequestedFor(urlPathEqualTo("/v1/messages")));
    }

    @Test
    void a_blank_question_or_a_malformed_ticker_is_400() throws Exception {
        mvc.perform(post(ASK).contentType(MediaType.APPLICATION_JSON).content("{\"question\": \"  \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(ASK).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(ASK).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\": \"Why is it down?\", \"ticker\": \"not a ticker\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void an_unknown_answer_is_404() throws Exception {
        mvc.perform(get(ASK + "/" + UUID.randomUUID())).andExpect(status().isNotFound());
    }

    @Test
    void a_used_up_budget_is_429_before_any_call() throws Exception {
        jdbc.update("INSERT INTO ai_daily_usage (usage_date, feature, call_count, cost_usd) VALUES (?, ?, 1, 1.00)",
                LocalDate.now(ZoneOffset.UTC), "research-answer");

        mvc.perform(post(ASK).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\": \"Why is Apple down?\", \"ticker\": \"AAPL\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.feature").value("research-answer"));
        WIREMOCK.verify(0, postRequestedFor(urlPathEqualTo("/v1/messages")));
    }

    @Test
    void an_unrecorded_question_in_replay_mode_is_422() throws Exception {
        mvc.perform(post(ASK).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\": \"Why is Apple down this time?\", \"ticker\": \"AAPL\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.feature").value("research-answer"));
        WIREMOCK.verify(0, postRequestedFor(urlPathEqualTo("/v1/messages")));
    }
}
