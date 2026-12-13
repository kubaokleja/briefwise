package com.briefwise.research.infrastructure.ai;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.notContaining;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.model.ClaimDraft;
import com.briefwise.shared.domain.exception.UsageLimitExceededException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * The real answer adapter against WireMock standing in for the Anthropic Messages API (never a live call): request
 * shape, valid, empty, malformed then re-ask, malformed twice, a fabricated source id (passed on, not re-asked),
 * timeout, 529, budget, and record-then-replay. Replay on with {@code on-miss: fallback} and the log emptied before
 * each test, as in {@code LlmNewsSummarizerIT}. Replay with {@code fail}: {@link ReplayResearchAnswerIT}.
 */
@TestPropertySource(properties = "briefwise.llm.replay.on-miss=fallback")
class LlmResearchAnswererIT extends AbstractIntegrationTest {

    private static final String MESSAGES = "/v1/messages";
    private static final String QUESTION = "Why is Apple down today?";

    @Autowired
    LlmResearchAnswerer answerer;

    @Autowired
    ResearchAnswerPrompt prompt;

    @Autowired
    JdbcTemplate jdbc;

    static AnswerRequest request() {
        return ResearchAnswerPromptTest.request(QUESTION);
    }

    @BeforeEach
    void setUp() {
        WIREMOCK.resetAll();
        jdbc.update("DELETE FROM ai_generation_log");
        jdbc.update("DELETE FROM ai_daily_usage");
    }

    private static String fixture(String name) {
        try (InputStream in = LlmResearchAnswererIT.class.getResourceAsStream("/anthropic/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private List<Map<String, Object>> logRows() {
        return jdbc.queryForList("SELECT * FROM ai_generation_log ORDER BY created_at, id");
    }

    private void useUpBudget() {
        jdbc.update("""
                INSERT INTO ai_daily_usage (usage_date, feature, call_count, cost_usd) VALUES (?, ?, 1, 1.00)
                ON CONFLICT (usage_date, feature) DO UPDATE SET cost_usd = 1.00""",
                LocalDate.now(ZoneOffset.UTC), "research-answer");
    }

    @Test
    void valid_answer_is_drafted_logged_against_the_answer_and_counted() {
        WIREMOCK.stubFor(post(urlPathEqualTo(MESSAGES)).willReturn(okJson(fixture("research-answer-valid.json"))));

        AnswererResult result = answerer.answer(request());

        assertThat(result).isInstanceOfSatisfying(AnswererResult.Drafted.class, d -> {
            assertThat(d.claims()).containsExactly(
                    new ClaimDraft("Apple closed at 189.50, down 2.31% on the day.", List.of("M1"),
                            "AAPL closed at 189.50 on 2026-11-27, down 4.48 (2.31%)"),
                    new ClaimDraft("Apple reported quarterly revenue below analyst estimates.", List.of("N1"),
                            "iPhone sales fell short of forecasts"));
            assertThat(d.model()).isEqualTo("claude-haiku-5-5");
            assertThat(d.promptVersion()).isEqualTo(prompt.version());
            assertThat(d.generationId()).contains((UUID) logRows().getFirst().get("id"));
        });
        assertThat(logRows()).singleElement().satisfies(row -> {
            assertThat(row).containsEntry("feature", "research-answer")
                    .containsEntry("model", "claude-haiku-5-5")
                    .containsEntry("prompt_version", prompt.version())
                    .containsEntry("is_fallback", false)
                    .containsEntry("subject_id", request().answerId());
            assertThat((BigDecimal) row.get("cost_usd")).isPositive();
        });
        assertThat(jdbc.queryForObject("SELECT call_count FROM ai_daily_usage WHERE feature = ? AND usage_date = ?",
                Integer.class, "research-answer", LocalDate.now(ZoneOffset.UTC))).isEqualTo(1);
    }

    @Test
    void request_uses_native_structured_output_low_effort_and_explicit_max_tokens() {
        WIREMOCK.stubFor(post(urlPathEqualTo(MESSAGES)).willReturn(okJson(fixture("research-answer-valid.json"))));

        answerer.answer(request());

        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo(MESSAGES))
                .withRequestBody(matchingJsonPath("$.model", equalTo("claude-haiku-5-5")))
                .withRequestBody(matchingJsonPath("$.max_tokens", equalTo("2048")))
                .withRequestBody(matchingJsonPath("$.output_config.effort", equalTo("low")))
                .withRequestBody(matchingJsonPath("$.output_config.format.type", equalTo("json_schema")))
                .withRequestBody(matchingJsonPath("$.output_config.format.schema.properties.claims"))
                .withRequestBody(matchingJsonPath("$.messages[0].content", equalTo(prompt.render(request()))))
                .withRequestBody(notContaining("\"temperature\"")));
    }

    @Test
    void no_claims_is_a_valid_i_dont_know() {
        WIREMOCK.stubFor(post(urlPathEqualTo(MESSAGES)).willReturn(okJson(fixture("research-answer-empty.json"))));

        assertThat(answerer.answer(request())).isInstanceOfSatisfying(AnswererResult.Drafted.class,
                d -> assertThat(d.claims()).isEmpty());
        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo(MESSAGES)));
    }

    @Test
    void a_fabricated_source_id_is_passed_on_for_the_validator_without_a_re_ask() {
        WIREMOCK.stubFor(post(urlPathEqualTo(MESSAGES))
                .willReturn(okJson(fixture("research-answer-fabricated-id.json"))));

        assertThat(answerer.answer(request())).isInstanceOfSatisfying(AnswererResult.Drafted.class,
                d -> assertThat(d.claims()).singleElement()
                        .satisfies(c -> assertThat(c.sourceIds()).containsExactly("F9")));
        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo(MESSAGES)));
    }

    @Test
    void malformed_answer_is_asked_again_and_both_calls_are_logged() {
        WIREMOCK.stubFor(post(urlPathEqualTo(MESSAGES)).inScenario("re-ask").whenScenarioStateIs(STARTED)
                .willReturn(okJson(fixture("research-answer-malformed.json"))).willSetStateTo("second"));
        WIREMOCK.stubFor(post(urlPathEqualTo(MESSAGES)).inScenario("re-ask").whenScenarioStateIs("second")
                .willReturn(okJson(fixture("research-answer-valid.json"))));

        assertThat(answerer.answer(request())).isInstanceOf(AnswererResult.Drafted.class);

        assertThat(logRows()).hasSize(2);
        assertThat(logRows()).extracting(row -> row.get("replay_key") != null).containsExactlyInAnyOrder(false, true);
    }

    @Test
    void malformed_answer_twice_fails_as_invalid_output_and_flags_the_last_call() {
        WIREMOCK.stubFor(post(urlPathEqualTo(MESSAGES))
                .willReturn(okJson(fixture("research-answer-malformed.json"))));

        assertThat(answerer.answer(request()))
                .isEqualTo(new AnswererResult.Failed(LlmResearchAnswerer.INVALID_OUTPUT));
        WIREMOCK.verify(2, postRequestedFor(urlPathEqualTo(MESSAGES)));
        assertThat(logRows()).extracting(row -> row.get("is_fallback")).containsExactlyInAnyOrder(false, true);
    }

    @Test
    void timeout_is_a_provider_error_without_a_re_ask() {
        WIREMOCK.stubFor(post(urlPathEqualTo(MESSAGES))
                .willReturn(okJson(fixture("research-answer-valid.json")).withFixedDelay(4_000)));

        assertThat(answerer.answer(request()))
                .isEqualTo(new AnswererResult.Failed(LlmResearchAnswerer.PROVIDER_ERROR));
        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo(MESSAGES)));
        assertThat(logRows()).singleElement().satisfies(row -> assertThat(row).containsEntry("is_fallback", true));
    }

    @Test
    void overloaded_provider_is_a_provider_error() {
        WIREMOCK.stubFor(post(urlPathEqualTo(MESSAGES)).willReturn(aResponse().withStatus(529)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\",\"message\":\"Overloaded\"}}")));

        assertThat(answerer.answer(request()))
                .isEqualTo(new AnswererResult.Failed(LlmResearchAnswerer.PROVIDER_ERROR));
    }

    @Test
    void used_up_budget_stops_a_live_call_without_any_request() {
        useUpBudget();

        assertThatThrownBy(() -> answerer.answer(request())).isInstanceOf(UsageLimitExceededException.class);
        WIREMOCK.verify(0, postRequestedFor(urlPathEqualTo(MESSAGES)));
        assertThat(logRows()).isEmpty();
    }

    @Test
    void recorded_answer_is_replayed_for_the_same_input_even_with_the_budget_used_up() {
        WIREMOCK.stubFor(post(urlPathEqualTo(MESSAGES)).willReturn(okJson(fixture("research-answer-valid.json"))));
        AnswererResult live = answerer.answer(request());
        useUpBudget();

        AnswererResult replayed = answerer.answer(request());

        // Free, so not gated (ADR 0038); a replayed answer is not logged again, so it carries no log entry.
        assertThat(((AnswererResult.Drafted) replayed).claims()).isEqualTo(((AnswererResult.Drafted) live).claims());
        assertThat(((AnswererResult.Drafted) replayed).generationId()).isEmpty();
        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo(MESSAGES)));
        assertThat(logRows()).hasSize(1);
    }
}
