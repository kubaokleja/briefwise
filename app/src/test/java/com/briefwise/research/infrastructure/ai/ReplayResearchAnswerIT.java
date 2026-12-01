package com.briefwise.research.infrastructure.ai;

import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.aiops.AiopsFacade;
import com.briefwise.aiops.AiopsFacade.GenerationEntry;
import com.briefwise.aiops.AiopsFacade.ReplayRequest;
import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.model.ClaimDraft;
import com.briefwise.shared.domain.exception.ReplayMissException;
import com.briefwise.shared.domain.model.TokenCount;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The {@code test} profile as CI runs it ({@code replay} + {@code on-miss: fail}, ADR 0015): a recorded answer is
 * replayed with zero HTTP requests and no new log row or usage, even with the budget used up (ADR 0038: replayed
 * calls cost nothing and are not gated); a missing recording throws {@code ReplayMissException} (HTTP 422).
 */
class ReplayResearchAnswerIT extends AbstractIntegrationTest {

    private static final String RECORDED = "{\"claims\": [{\"text\": \"Apple fell 2.31%.\", \"sourceIds\": "
            + "[\"M1\"], \"quote\": \"AAPL closed at 189.50 on 2026-11-27\"}]}";

    @Autowired
    LlmResearchAnswerer answerer;

    @Autowired
    ResearchAnswerPrompt prompt;

    @Autowired
    AiopsFacade aiops;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        WIREMOCK.resetAll();
        jdbc.update("DELETE FROM ai_generation_log");
        jdbc.update("DELETE FROM ai_daily_usage");
    }

    @Test
    void recorded_answer_is_replayed_without_an_http_call_a_log_row_usage_or_budget() {
        AnswerRequest request = LlmResearchAnswererIT.request();
        aiops.recordGeneration(new GenerationEntry("research-answer", "claude-haiku-5-5", Optional.empty(),
                prompt.version(), "recorded", Optional.of(RECORDED), new TokenCount(1900, 200),
                Duration.ofMillis(900), false, Optional.empty(), Optional.of(new ReplayRequest("research-answer",
                "claude-haiku-5-5", prompt.version(), prompt.render(request)))));
        jdbc.update("DELETE FROM ai_daily_usage");
        jdbc.update("INSERT INTO ai_daily_usage (usage_date, feature, call_count, cost_usd) VALUES (?, ?, 1, 1.00)",
                LocalDate.now(ZoneOffset.UTC), "research-answer");

        AnswererResult result = answerer.answer(request);

        assertThat(result).isEqualTo(new AnswererResult.Drafted(List.of(new ClaimDraft("Apple fell 2.31%.",
                List.of("M1"), "AAPL closed at 189.50 on 2026-11-27")), "claude-haiku-5-5", prompt.version(),
                Optional.empty()));
        WIREMOCK.verify(0, postRequestedFor(urlPathEqualTo("/v1/messages")));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_generation_log", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT call_count FROM ai_daily_usage", Integer.class)).isEqualTo(1);
    }

    @Test
    void missing_recording_throws_and_never_calls_the_model() {
        assertThatThrownBy(() -> answerer.answer(LlmResearchAnswererIT.request()))
                .isInstanceOf(ReplayMissException.class);
        WIREMOCK.verify(0, postRequestedFor(urlPathEqualTo("/v1/messages")));
    }
}
