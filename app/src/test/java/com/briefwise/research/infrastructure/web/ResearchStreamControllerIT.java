package com.briefwise.research.infrastructure.web;

import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.research.ResearchFacade;
import com.briefwise.shared.domain.model.Ticker;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * {@code POST /api/research/answers/stream} (ADR 0039) over Postgres with the synthetic AAPL 10-K and two far-future
 * closes; WireMock stands in for the Anthropic API. Same properties as {@code ResearchAnswerFacadeIT} (one shared
 * context): replay {@code on-miss: fallback}, so a first question is a recorded live call.
 * <ul>
 *   <li>answered: {@code started}, the five steps in order, one {@code answer} equal to the stored answer;</li>
 *   <li>a refused question: {@code started} and the {@code answer}, no steps, no LLM call;</li>
 *   <li>before the stream: a used-up budget is a plain 429 ProblemDetail, a blank question 400;</li>
 *   <li>after the start: the budget runs out between the first attempt and the re-ask, an {@code error} event 429.</li>
 * </ul>
 */
@TestPropertySource(properties = {"briefwise.llm.replay.on-miss=fallback", "spring.ai.anthropic.timeout=10s"})
class ResearchStreamControllerIT extends AbstractIntegrationTest {

    private static final String STREAM = "/api/research/answers/stream";
    private static final String CORRELATION_ID = "it-research-stream-1";
    private static final String MOVE_QUOTE = "down 10.00 (5.00%) from the previous close of 200.00";

    private static final String ANSWERED = """
            {"id": "msg_test_research_stream_it", "type": "message", "role": "assistant",
             "model": "claude-haiku-5-5",
             "content": [{"type": "text", "text": "{\\"claims\\": [\
            {\\"text\\": \\"Apple closed 5.00%% lower at 190.00.\\", \\"sourceIds\\": [\\"M1\\"], \
            \\"quote\\": \\"%s\\"}]}"}],
             "stop_reason": "end_turn", "stop_sequence": null,
             "usage": {"input_tokens": 2100, "output_tokens": 120}}
            """.formatted(MOVE_QUOTE);

    /** Not JSON: the adapter re-asks, and the re-ask is gated again. Costs 0.001 USD on Haiku 5.5. */
    private static final String MALFORMED = """
            {"id": "msg_test_research_stream_bad", "type": "message", "role": "assistant",
             "model": "claude-haiku-5-5",
             "content": [{"type": "text", "text": "Apple is down because of iPhone sales."}],
             "stop_reason": "end_turn", "stop_sequence": null,
             "usage": {"input_tokens": 10000, "output_tokens": 0}}
            """;

    @Autowired
    MockMvc mvc;

    @Autowired
    ResearchFacade facade;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        WIREMOCK.resetAll();
        jdbc.update("DELETE FROM ai_generation_log");
        jdbc.update("DELETE FROM ai_daily_usage");
        jdbc.update("DELETE FROM news_portfolio_summaries");
        jdbc.update("DELETE FROM news_outbox");
        jdbc.update("DELETE FROM news_items");
        jdbc.update("DELETE FROM research_filings");
        facade.ingestFiling(new Ticker("AAPL"), "0000320193-26-000026");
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
    void an_answer_streams_its_steps_then_the_stored_answer() throws Exception {
        WIREMOCK.stubFor(WireMock.post(urlPathEqualTo("/v1/messages")).willReturn(okJson(ANSWERED)));

        MvcResult result = stream("{\"question\": \"Why is Apple down?\", \"ticker\": \"AAPL\"}");

        assertThat(result.getResponse().getHeader("X-Correlation-ID")).isEqualTo(CORRELATION_ID);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
        List<Event> events = events(result);
        assertThat(events).extracting(Event::name)
                .containsExactly("started", "step", "step", "step", "step", "step", "answer");
        assertThat(events.subList(0, 6)).allSatisfy(e ->   // the answer is the plain response JSON
                assertThat(JsonPath.<String>read(e.data(), "$.correlationId")).isEqualTo(CORRELATION_ID));
        assertThat(events.subList(1, 6)).extracting(e -> JsonPath.<String>read(e.data(), "$.step"))
                .containsExactly("RETRIEVING", "SOURCES_FOUND", "ANSWERING", "VALIDATING", "COMPLIANCE");
        String sources = events.get(2).data();
        assertThat(JsonPath.<Boolean>read(sources, "$.move")).isTrue();
        assertThat(JsonPath.<Integer>read(sources, "$.filings")).isPositive();
        assertThat(JsonPath.<Integer>read(sources, "$.news")).isZero();
        assertThat(JsonPath.<Object>read(events.get(1).data(), "$.filings")).isNull();

        String id = JsonPath.read(events.getFirst().data(), "$.id");
        String answer = events.getLast().data();
        assertThat(JsonPath.<String>read(answer, "$.id")).isEqualTo(id);
        assertThat(JsonPath.<String>read(answer, "$.status")).isEqualTo("ANSWERED");
        assertThat(JsonPath.<String>read(answer, "$.text")).isEqualTo("Apple closed 5.00% lower at 190.00. [M1]");

        String stored = mvc.perform(get("/api/research/answers/" + id)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(JsonPath.<Object>read(answer, "$")).isEqualTo(JsonPath.read(stored, "$"));
        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo("/v1/messages")));
    }

    @Test
    void a_refused_question_streams_no_steps_and_calls_no_model() throws Exception {
        List<Event> events = events(stream("{\"question\": \"Will Apple recover next week?\"}"));

        assertThat(events).extracting(Event::name).containsExactly("started", "answer");
        assertThat(JsonPath.<String>read(events.getLast().data(), "$.status")).isEqualTo("REFUSED");
        WIREMOCK.verify(0, postRequestedFor(urlPathEqualTo("/v1/messages")));
    }

    @Test
    void a_used_up_budget_or_a_blank_question_fails_before_the_stream() throws Exception {
        usage("1.00");
        mvc.perform(post(STREAM).contentType(MediaType.APPLICATION_JSON).accept(MediaType.TEXT_EVENT_STREAM)
                        .content("{\"question\": \"Why is Apple down?\", \"ticker\": \"AAPL\"}"))
                .andExpect(request().asyncNotStarted())
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Content-Type", MediaType.APPLICATION_PROBLEM_JSON_VALUE))
                .andExpect(jsonPath("$.feature").value("research-answer"));

        mvc.perform(post(STREAM).contentType(MediaType.APPLICATION_JSON).accept(MediaType.TEXT_EVENT_STREAM)
                        .content("{\"question\": \" \"}"))
                .andExpect(request().asyncNotStarted())
                .andExpect(status().isBadRequest());
        WIREMOCK.verify(0, postRequestedFor(urlPathEqualTo("/v1/messages")));
    }

    @Test
    void a_budget_used_up_during_the_answer_is_an_error_event() throws Exception {
        usage("0.0495");   // under the 0.05 limit: the pre-check passes; the first attempt (0.001) uses it up
        WIREMOCK.stubFor(WireMock.post(urlPathEqualTo("/v1/messages")).willReturn(okJson(MALFORMED)));

        List<Event> events = events(stream("{\"question\": \"Why is Apple down?\", \"ticker\": \"AAPL\"}"));

        assertThat(events).extracting(Event::name).first().isEqualTo("started");
        assertThat(events).extracting(Event::name).last().isEqualTo("error");
        assertThat(events).extracting(Event::name).doesNotContain("answer");
        String error = events.getLast().data();
        assertThat(JsonPath.<Integer>read(error, "$.status")).isEqualTo(429);
        assertThat(JsonPath.<String>read(error, "$.feature")).isEqualTo("research-answer");
        assertThat(JsonPath.<String>read(error, "$.correlationId")).isEqualTo(CORRELATION_ID);
        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo("/v1/messages")));   // the re-ask never went out
    }

    private void usage(String costUsd) {
        jdbc.update("INSERT INTO ai_daily_usage (usage_date, feature, call_count, cost_usd) VALUES (?, ?, 1, ?)",
                LocalDate.now(ZoneOffset.UTC), "research-answer", new BigDecimal(costUsd));
    }

    /** Posts a question and waits until the emitter completes (MockMvc collects every event in the body). */
    private MvcResult stream(String body) throws Exception {
        MvcResult result = mvc.perform(post(STREAM).contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM).header("X-Correlation-ID", CORRELATION_ID).content(body))
                .andExpect(request().asyncStarted())
                .andReturn();
        result.getAsyncResult(30_000);
        return result;
    }

    record Event(String name, String data) {}

    /** Parses {@code event:} / {@code data:} lines; an empty line ends an event. */
    private static List<Event> events(MvcResult result) throws Exception {
        List<Event> events = new ArrayList<>();
        String name = null;
        StringBuilder data = new StringBuilder();
        for (String line : result.getResponse().getContentAsString(StandardCharsets.UTF_8).split("\n", -1)) {
            if (line.startsWith("event:")) {
                name = line.substring("event:".length()).strip();
            } else if (line.startsWith("data:")) {
                data.append(line.substring("data:".length()));
            } else if (line.isEmpty() && name != null) {
                events.add(new Event(name, data.toString()));
                name = null;
                data.setLength(0);
            }
        }
        return events;
    }
}
