package com.briefwise.research;

import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.research.ResearchFacade.AnswerSourceView;
import com.briefwise.research.ResearchFacade.AskRequest;
import com.briefwise.research.ResearchFacade.ClaimView;
import com.briefwise.research.ResearchFacade.DroppedClaimView;
import com.briefwise.research.ResearchFacade.ResearchAnswerView;
import com.briefwise.shared.domain.exception.ResourceNotFoundException;
import com.briefwise.shared.domain.model.Ticker;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * {@link ResearchFacade#ask} end to end over Postgres: the synthetic AAPL 10-K from the test snapshot, two closes of a
 * far-future day (so they are the latest move), no news; WireMock stands in for the Anthropic API (never a live call).
 * Replay with {@code on-miss: fallback}: the first answer is a live call, recorded; the same question again is
 * replayed. Replay with {@code fail} (CI): {@code ReplayResearchAnswerIT}.
 */
// 10s instead of the profile's 2s: a cold first call over WireMock can take longer, and a timeout would be a
// provider error (an unrecorded fallback), not the answer these tests are about.
@TestPropertySource(properties = {"briefwise.llm.replay.on-miss=fallback", "spring.ai.anthropic.timeout=10s"})
class ResearchAnswerFacadeIT extends AbstractIntegrationTest {

    private static final Ticker AAPL = new Ticker("AAPL");
    private static final String QUESTION = "Why is Apple down?";
    private static final String MOVE_QUOTE = "down 10.00 (5.00%) from the previous close of 200.00";

    /** One claim on the move (kept) and one citing a source that was never supplied (dropped). */
    private static final String RESPONSE = """
            {"id": "msg_test_research_answer_it", "type": "message", "role": "assistant",
             "model": "claude-haiku-5-5",
             "content": [{"type": "text", "text": "{\\"claims\\": [\
            {\\"text\\": \\"Apple closed 5.00%% lower at 190.00.\\", \\"sourceIds\\": [\\"M1\\"], \
            \\"quote\\": \\"%s\\"}, \
            {\\"text\\": \\"Analysts cut their targets.\\", \\"sourceIds\\": [\\"F9\\"], \
            \\"quote\\": \\"analysts cut their price targets\\"}]}"}],
             "stop_reason": "end_turn", "stop_sequence": null,
             "usage": {"input_tokens": 2100, "output_tokens": 180}}
            """.formatted(MOVE_QUOTE);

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
        facade.ingestFiling(AAPL, "0000320193-26-000026");
        insertClose("2099-01-02", "200.00");
        insertClose("2099-01-05", "190.00");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM daily_prices WHERE trade_date >= '2099-01-01'");
    }

    private void insertClose(String date, String close) {
        jdbc.update("""
                INSERT INTO daily_prices (instrument_id, trade_date, close, volume)
                SELECT id, ?::date, ?::numeric, 1000 FROM instruments WHERE ticker = 'AAPL'
                """, date, close);
    }

    @Test
    void a_question_is_answered_from_cited_sources_stored_logged_and_reloadable() {
        WIREMOCK.stubFor(post(urlPathEqualTo("/v1/messages")).willReturn(okJson(RESPONSE)));

        ResearchAnswerView answer = facade.ask(new AskRequest(QUESTION, Optional.empty()));   // rewriter: Apple

        assertThat(answer.status()).isEqualTo("ANSWERED");
        assertThat(answer.tickers()).containsExactly(AAPL);
        assertThat(answer.aiGenerated()).isTrue();
        assertThat(answer.claims()).extracting(ClaimView::text).containsExactly("Apple closed 5.00% lower at 190.00.");
        assertThat(answer.text()).isEqualTo("Apple closed 5.00% lower at 190.00. [M1]");
        assertThat(answer.dropped()).extracting(DroppedClaimView::reason).containsExactly("UNKNOWN_SOURCE");
        assertThat(answer.sources()).extracting(AnswerSourceView::id).first().isEqualTo("M1");
        assertThat(answer.sources()).extracting(AnswerSourceView::type).contains("MARKET_DATA", "FILING")
                .doesNotContain("NEWS");
        assertThat(answer.sources().getFirst().text()).contains(MOVE_QUOTE);
        assertThat(answer.confidence()).isPresent();
        assertThat(answer.model()).contains("claude-haiku-5-5");
        assertThat(answer.refusalRule()).isEmpty();

        assertThat(facade.getAnswer(answer.id())).isEqualTo(answer);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_generation_log WHERE feature = 'research-answer' "
                + "AND subject_id = ?", Integer.class, answer.id())).isEqualTo(1);
    }

    @Test
    void the_same_question_again_is_replayed_without_a_second_call() {
        WIREMOCK.stubFor(post(urlPathEqualTo("/v1/messages")).willReturn(okJson(RESPONSE)));
        ResearchAnswerView first = facade.ask(new AskRequest(QUESTION, Optional.of(AAPL)));
        assertThat(first.status()).as("the live call must succeed to be recorded").isEqualTo("ANSWERED");

        ResearchAnswerView second = facade.ask(new AskRequest(QUESTION, Optional.of(AAPL)));

        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo("/v1/messages")));
        assertThat(second.id()).isNotEqualTo(first.id());
        assertThat(second.claims()).isEqualTo(first.claims());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM research_answers WHERE id IN (?, ?)", Integer.class,
                first.id(), second.id())).isEqualTo(2);
    }

    @Test
    void a_forecast_question_is_refused_and_stored_without_an_llm_call() {
        ResearchAnswerView answer = facade.ask(new AskRequest("Will Apple recover next week?", Optional.of(AAPL)));

        assertThat(answer.status()).isEqualTo("REFUSED");
        assertThat(answer.refusalRule()).contains("NO_FORECAST");
        assertThat(answer.aiGenerated()).isFalse();
        assertThat(answer.sources()).isEmpty();
        assertThat(facade.getAnswer(answer.id()).status()).isEqualTo("REFUSED");
        WIREMOCK.verify(0, postRequestedFor(urlPathEqualTo("/v1/messages")));
    }

    @Test
    void an_unknown_answer_is_not_found_and_a_blank_question_is_rejected() {
        assertThatThrownBy(() -> facade.getAnswer(UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> facade.ask(new AskRequest(" ", Optional.empty())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(jdbc.queryForList("SELECT id FROM research_answers WHERE question = ' '")).isEqualTo(List.of());
    }
}
